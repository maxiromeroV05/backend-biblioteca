package com.biblioteca.gateway;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Tabla de rutas del gateway: prefijo de la ruta -> URL base del microservicio.
 * Gana el prefijo más largo, así "/api/kafka/**" se resuelve antes que "/api/**".
 */
public final class RouteTable {

    public record Route(String id, String prefix, String target) {
    }

    private final List<Route> routes;

    public RouteTable(List<Route> routes) {
        List<Route> ordenadas = new ArrayList<>(routes);
        ordenadas.sort((a, b) -> Integer.compare(b.prefix().length(), a.prefix().length()));
        this.routes = Collections.unmodifiableList(ordenadas);
    }

    public Optional<Route> resolve(String path) {
        if (path == null) {
            return Optional.empty();
        }
        for (Route route : routes) {
            if (path.equals(route.prefix()) || path.startsWith(route.prefix() + "/")) {
                return Optional.of(route);
            }
        }
        return Optional.empty();
    }

    public List<Route> routes() {
        return routes;
    }
}
