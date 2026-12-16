package com.biblioteca.gateway;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Rutas y límites del gateway. Las URL de destino vienen del entorno (docker-compose). */
@Configuration
public class GatewayConfig {

    @Bean
    RouteTable routeTable(@Value("${gateway.routes.api}") String api,
                          @Value("${gateway.routes.kafka-admin}") String kafkaAdmin,
                          @Value("${gateway.routes.rabbit-admin}") String rabbitAdmin) {
        return new RouteTable(List.of(
                new RouteTable.Route("kafka-admin", "/api/kafka", sinBarraFinal(kafkaAdmin)),
                new RouteTable.Route("rabbit-admin", "/api/rabbit", sinBarraFinal(rabbitAdmin)),
                new RouteTable.Route("biblioteca-api", "/api", sinBarraFinal(api))));
    }

    @Bean
    RateLimiter rateLimiter(@Value("${gateway.rate-limit-per-minute:300}") int maxPorMinuto) {
        return new RateLimiter(maxPorMinuto);
    }

    private static String sinBarraFinal(String url) {
        return url.replaceAll("/+$", "");
    }
}
