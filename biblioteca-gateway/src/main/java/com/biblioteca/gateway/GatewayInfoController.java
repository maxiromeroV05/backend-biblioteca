package com.biblioteca.gateway;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints propios del API Manager (no se reenvían):
 *   GET /gateway/health  público, para monitoreo.
 *   GET /gateway/info    solo ADMIN: rutas publicadas, IDaaS y políticas activas.
 *   GET /api/me          con JWT: email y rol del usuario (lo usa el front para mostrar el rol).
 */
@RestController
public class GatewayInfoController {

    private final RouteTable routeTable;
    private final RateLimiter rateLimiter;
    private final RolesUsuario roles;
    private final String issuer;
    private final String audience;

    public GatewayInfoController(RouteTable routeTable,
                                 RateLimiter rateLimiter,
                                 RolesUsuario roles,
                                 @Value("${app.security.issuer-uri}") String issuer,
                                 @Value("${app.security.audience}") String audience) {
        this.routeTable = routeTable;
        this.rateLimiter = rateLimiter;
        this.roles = roles;
        this.issuer = issuer;
        this.audience = audience;
    }

    @GetMapping("/gateway/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "servicio", "biblioteca-gateway");
    }

    /** Más específico que "/api/**": lo responde el gateway, no se reenvía al backend. */
    @GetMapping("/api/me")
    public Map<String, Object> me(JwtAuthenticationToken auth) {
        String email = auth.getToken().getClaimAsString("email");
        Map<String, Object> me = new LinkedHashMap<>();
        me.put("uid", auth.getToken().getSubject());
        me.put("email", email);
        me.put("rol", roles.rol(email));
        me.put("roles", roles.rolesEfectivos(email));
        return me;
    }

    @GetMapping("/gateway/info")
    public Map<String, Object> info() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("servicio", "biblioteca-gateway (API Manager)");
        info.put("idaas", Map.of("proveedor", "Firebase Authentication", "issuer", issuer, "audience", audience));
        info.put("politicas", Map.of(
                "jwt", "RS256 validado contra JWKS de Google (issuer + audience + expiración)",
                "publico", List.of("/api/public/**", "GET /api/libros/**", "GET /api/autores/**", "GET /api/categorias/**"),
                "limitePorMinuto", rateLimiter.maxPorMinuto(),
                "roles", "ADMIN > TRABAJADOR > INVITADO (por email, ver ROLES_ADMIN / ROLES_TRABAJADOR)"));
        info.put("rutas", routeTable.routes().stream()
                .map(r -> Map.of("id", r.id(), "prefijo", r.prefix() + "/**", "destino", r.target()))
                .toList());
        return info;
    }
}
