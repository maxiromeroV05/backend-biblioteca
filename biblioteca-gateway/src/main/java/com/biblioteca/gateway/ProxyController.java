package com.biblioteca.gateway;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Duration;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Proxy inverso del API Manager. Cuando una petición llega aquí, Spring Security ya
 * validó el JWT (o la ruta es pública), así que solo queda: aplicar el límite de
 * peticiones, elegir el microservicio por prefijo y reenviar método, ruta, query,
 * cabeceras (incluido el Bearer, que el backend vuelve a validar) y cuerpo.
 */
@RestController
public class ProxyController {

    private static final Logger log = LoggerFactory.getLogger(ProxyController.class);

    /** Cabeceras de salto (hop-by-hop) o que el cliente HTTP de Java no permite fijar. */
    private static final Set<String> NO_REENVIAR = Set.of(
            "host", "connection", "content-length", "transfer-encoding", "upgrade", "expect",
            "keep-alive", "te", "trailer", "proxy-connection", "proxy-authorization", "http2-settings",
            // El CORS lo resuelve el gateway; si se reenviara Origin, el backend
            // aplicaría su propia política CORS a una llamada servidor-a-servidor.
            "origin");

    private static final Set<String> NO_DEVOLVER = Set.of(
            "connection", "content-length", "transfer-encoding", "keep-alive", "te", "trailer",
            "upgrade", "vary");

    private final RouteTable routeTable;
    private final RateLimiter rateLimiter;
    private final HttpClient httpClient;
    private final Duration timeout;

    public ProxyController(RouteTable routeTable,
                           RateLimiter rateLimiter,
                           @Value("${gateway.timeout-seconds:30}") long timeoutSeconds) {
        this.routeTable = routeTable;
        this.rateLimiter = rateLimiter;
        this.timeout = Duration.ofSeconds(timeoutSeconds);
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @RequestMapping("/api/**")
    public void proxy(HttpServletRequest request, HttpServletResponse response) throws IOException {
        long inicio = System.currentTimeMillis();
        String requestId = Optional.ofNullable(request.getHeader("X-Request-Id"))
                .filter(id -> !id.isBlank() && id.length() <= 100)
                .orElse(UUID.randomUUID().toString());
        response.setHeader("X-Request-Id", requestId);

        String path = request.getRequestURI();
        String cliente = ipCliente(request);
        String usuario = Optional.ofNullable(request.getUserPrincipal()).map(Principal::getName).orElse("anonimo");

        if (!rateLimiter.permitir(cliente, inicio)) {
            response.setHeader("Retry-After", "60");
            escribirError(response, 429, "Demasiadas peticiones: límite de "
                    + rateLimiter.maxPorMinuto() + " por minuto");
            log.warn("{} {} -> RECHAZADA 429 (límite) cliente={} usuario={} id={}",
                    request.getMethod(), path, cliente, usuario, requestId);
            return;
        }

        Optional<RouteTable.Route> ruta = routeTable.resolve(path);
        if (ruta.isEmpty()) {
            escribirError(response, 404, "No existe una ruta configurada en el gateway para " + path);
            return;
        }
        RouteTable.Route route = ruta.get();
        response.setHeader("X-Gateway-Route", route.id());

        String query = request.getQueryString();
        URI destino = URI.create(route.target() + path + (query != null ? "?" + query : ""));

        byte[] cuerpo = request.getInputStream().readAllBytes();
        HttpRequest.Builder builder = HttpRequest.newBuilder(destino)
                .timeout(timeout)
                .method(request.getMethod(), cuerpo.length == 0
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(cuerpo));

        Enumeration<String> nombres = request.getHeaderNames();
        while (nombres.hasMoreElements()) {
            String nombre = nombres.nextElement();
            String minuscula = nombre.toLowerCase(Locale.ROOT);
            if (NO_REENVIAR.contains(minuscula) || minuscula.startsWith("x-forwarded-")
                    || minuscula.equals("x-request-id")) {
                continue;
            }
            Enumeration<String> valores = request.getHeaders(nombre);
            while (valores.hasMoreElements()) {
                builder.header(nombre, valores.nextElement());
            }
        }
        builder.header("X-Request-Id", requestId);
        builder.header("X-Forwarded-For", cliente);
        builder.header("X-Forwarded-Proto",
                Optional.ofNullable(request.getHeader("X-Forwarded-Proto")).orElse(request.getScheme()));
        builder.header("X-Forwarded-Host",
                Optional.ofNullable(request.getHeader("Host")).orElse(request.getServerName()));

        HttpResponse<byte[]> respuesta;
        try {
            respuesta = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (HttpTimeoutException e) {
            escribirError(response, 504, "El servicio " + route.id() + " no respondió a tiempo");
            log.error("{} {} -> {} TIMEOUT id={}", request.getMethod(), path, route.id(), requestId);
            return;
        } catch (ConnectException e) {
            escribirError(response, 502, "El servicio " + route.id() + " no está disponible");
            log.error("{} {} -> {} NO DISPONIBLE ({}) id={}", request.getMethod(), path, route.id(),
                    destino.getAuthority(), requestId);
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            escribirError(response, 502, "Petición interrumpida");
            return;
        } catch (IOException e) {
            escribirError(response, 502, "Error al contactar el servicio " + route.id());
            log.error("{} {} -> {} ERROR {} id={}", request.getMethod(), path, route.id(),
                    e.getMessage(), requestId);
            return;
        }

        response.setStatus(respuesta.statusCode());
        respuesta.headers().map().forEach((nombre, valores) -> copiarCabecera(response, nombre, valores));
        byte[] cuerpoRespuesta = respuesta.body();
        if (cuerpoRespuesta != null && cuerpoRespuesta.length > 0) {
            response.setContentLength(cuerpoRespuesta.length);
            response.getOutputStream().write(cuerpoRespuesta);
        }

        log.info("{} {} -> {} [{}] {} ms usuario={} id={}", request.getMethod(), path, route.id(),
                respuesta.statusCode(), System.currentTimeMillis() - inicio, usuario, requestId);
    }

    private static void copiarCabecera(HttpServletResponse response, String nombre, List<String> valores) {
        String minuscula = nombre.toLowerCase(Locale.ROOT);
        if (nombre.startsWith(":") || NO_DEVOLVER.contains(minuscula)
                || minuscula.startsWith("access-control-") || minuscula.equals("x-request-id")) {
            return;
        }
        for (int i = 0; i < valores.size(); i++) {
            if (i == 0) {
                response.setHeader(nombre, valores.get(i));   // reemplaza la cabecera por defecto del gateway
            } else {
                response.addHeader(nombre, valores.get(i));
            }
        }
    }

    /** Cloudflare Tunnel informa la IP real en CF-Connecting-IP; si no, X-Forwarded-For o la conexión. */
    private static String ipCliente(HttpServletRequest request) {
        String cf = request.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) {
            return cf.trim();
        }
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    static void escribirError(HttpServletResponse response, int status, String mensaje) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        String json = "{\"status\":" + status + ",\"error\":\"" + escaparJson(mensaje) + "\",\"origen\":\"biblioteca-gateway\"}";
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }

    static String escaparJson(String texto) {
        StringBuilder sb = new StringBuilder(texto.length());
        for (char c : texto.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
