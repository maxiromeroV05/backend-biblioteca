package com.biblioteca.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * API Manager de la solución (puerto 8090). Es el único punto de entrada del frontend:
 * valida el JWT emitido por el IDaaS (Firebase) y reenvía cada petición al microservicio
 * que corresponde según el prefijo de la ruta.
 */
@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
