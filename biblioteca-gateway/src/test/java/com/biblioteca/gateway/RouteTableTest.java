package com.biblioteca.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class RouteTableTest {

    private final RouteTable tabla = new RouteTable(List.of(
            new RouteTable.Route("biblioteca-api", "/api", "http://api:8080"),
            new RouteTable.Route("kafka-admin", "/api/kafka", "http://kafka:8081"),
            new RouteTable.Route("rabbit-admin", "/api/rabbit", "http://rabbit:8082")));

    @Test
    void elPrefijoMasLargoGana() {
        assertEquals("kafka-admin", tabla.resolve("/api/kafka/topics").orElseThrow().id());
        assertEquals("rabbit-admin", tabla.resolve("/api/rabbit/queues").orElseThrow().id());
        assertEquals("biblioteca-api", tabla.resolve("/api/libros/1").orElseThrow().id());
    }

    @Test
    void noConfundePrefijosParecidos() {
        // "/api/kafkaX" no es "/api/kafka/**": va a la API principal.
        assertEquals("biblioteca-api", tabla.resolve("/api/kafkaX").orElseThrow().id());
        assertFalse(tabla.resolve("/otra").isPresent());
    }

    @Test
    void limiteDePeticionesPorVentana() {
        RateLimiter limiter = new RateLimiter(2);
        assertTrue(limiter.permitir("ip", 0));
        assertTrue(limiter.permitir("ip", 1));
        assertFalse(limiter.permitir("ip", 2));
        assertTrue(limiter.permitir("ip", 60_001));   // nueva ventana
        assertTrue(limiter.permitir("otra-ip", 2));
    }
}
