package com.biblioteca.gateway;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Límite de peticiones por cliente con ventana fija de un minuto (en memoria).
 * Suficiente para una instancia del gateway; con varias réplicas habría que
 * moverlo a un almacén compartido (por ejemplo Redis).
 */
public final class RateLimiter {

    private static final long VENTANA_MS = 60_000L;

    private record Ventana(long inicio, int cantidad) {
    }

    private final int maxPorMinuto;
    private final Map<String, Ventana> ventanas = new ConcurrentHashMap<>();

    public RateLimiter(int maxPorMinuto) {
        this.maxPorMinuto = maxPorMinuto;
    }

    /** true si el cliente aún puede hacer la petición; un límite <= 0 desactiva el control. */
    public boolean permitir(String cliente, long ahoraMs) {
        if (maxPorMinuto <= 0) {
            return true;
        }
        Ventana v = ventanas.compute(cliente, (k, actual) ->
                (actual == null || ahoraMs - actual.inicio() >= VENTANA_MS)
                        ? new Ventana(ahoraMs, 1)
                        : new Ventana(actual.inicio(), actual.cantidad() + 1));
        if (ventanas.size() > 10_000) {
            ventanas.entrySet().removeIf(e -> ahoraMs - e.getValue().inicio() >= VENTANA_MS);
        }
        return v.cantidad() <= maxPorMinuto;
    }

    public int maxPorMinuto() {
        return maxPorMinuto;
    }
}
