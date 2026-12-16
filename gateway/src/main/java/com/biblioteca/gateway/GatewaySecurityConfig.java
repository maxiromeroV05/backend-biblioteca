package com.biblioteca.gateway;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Primera barrera de seguridad: el JWT del IDaaS (Firebase) se valida aquí, ANTES de
 * llegar a cualquier microservicio. Sin token o con token inválido/vencido -> 401 y la
 * petición nunca sale del gateway. Las mismas reglas públicas que el backend.
 */
@Configuration
@EnableWebSecurity
public class GatewaySecurityConfig {

    @Value("${app.security.jwk-set-uri}")
    private String jwkSetUri;

    @Value("${app.security.issuer-uri}")
    private String issuerUri;

    @Value("${app.security.audience}")
    private String audience;

    @Value("${app.security.cors-allowed-origins:http://localhost:4200}")
    private String[] corsAllowedOrigins;

    @Bean
    RolesUsuario rolesUsuario(@Value("${app.security.roles.admin:}") String admins,
                              @Value("${app.security.roles.trabajador:}") String trabajadores) {
        return new RolesUsuario(admins, trabajadores);
    }

    @Bean
    SecurityFilterChain gatewayFilterChain(HttpSecurity http,
                                           CorsConfigurationSource corsConfigurationSource,
                                           JwtDecoder jwtDecoder,
                                           RolesUsuario roles) throws Exception {
        AuthenticationEntryPoint unauthorized = new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED);

        return http
                // Stateless con Bearer en la cabecera (sin cookies): CSRF no aplica.
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e.authenticationEntryPoint(unauthorized))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/gateway/health", "/error").permitAll()
                        .requestMatchers("/api/public/**").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/libros/**", "/api/autores/**", "/api/categorias/**").permitAll()
                        // ---- Autorización por rol (ADMIN > TRABAJADOR > INVITADO), igual que el
                        // backend. Gana la primera regla que coincide; sin rol suficiente -> 403.
                        .requestMatchers("/gateway/info").hasRole(RolesUsuario.ADMIN)
                        .requestMatchers("/api/auditoria/**").hasRole(RolesUsuario.ADMIN)
                        .requestMatchers(HttpMethod.DELETE, "/api/**").hasRole(RolesUsuario.ADMIN)
                        .requestMatchers(HttpMethod.POST, "/api/kafka/publish*", "/api/rabbit/publish*")
                                .hasRole(RolesUsuario.TRABAJADOR)
                        .requestMatchers(HttpMethod.GET, "/api/kafka/**", "/api/rabbit/**", "/api/usuarios/**")
                                .hasRole(RolesUsuario.TRABAJADOR)
                        .requestMatchers("/api/kafka/**", "/api/rabbit/**", "/api/usuarios/**")
                                .hasRole(RolesUsuario.ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/**").hasRole(RolesUsuario.INVITADO)
                        .requestMatchers("/api/**").hasRole(RolesUsuario.TRABAJADOR)
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(unauthorized)
                        .jwt(jwt -> jwt
                                .decoder(jwtDecoder)
                                .jwtAuthenticationConverter(jwtAuthenticationConverter(roles))))
                .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(corsAllowedOrigins));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-Request-Id"));
        configuration.setExposedHeaders(List.of("Location", "X-Request-Id", "X-Gateway-Route", "Retry-After"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    JwtDecoder jwtDecoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();

        OAuth2TokenValidator<Jwt> issuerValidator = JwtValidators.createDefaultWithIssuer(issuerUri);
        OAuth2TokenValidator<Jwt> audienceValidator = new JwtClaimValidator<List<String>>(
                JwtClaimNames.AUD, aud -> aud != null && aud.contains(audience));

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuerValidator, audienceValidator));
        return decoder;
    }

    /** Nombre (email o UID) y roles efectivos del usuario a partir del JWT de Firebase. */
    private Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter(RolesUsuario roles) {
        return jwt -> {
            String email = jwt.getClaimAsString("email");
            String nombre = (email != null && !email.isBlank()) ? email : jwt.getSubject();
            List<GrantedAuthority> autoridades = roles.rolesEfectivos(email).stream()
                    .map(rol -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + rol))
                    .toList();
            return new JwtAuthenticationToken(jwt, autoridades, nombre);
        };
    }
}
