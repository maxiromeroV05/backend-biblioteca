package com.biblioteca.config;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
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
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@Profile("!dev")   // con el perfil "dev" se usa DevSecurityConfig (solo para pruebas locales)
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Value("${app.security.jwk-set-uri}")
    private String jwkSetUri;

    @Value("${app.security.issuer-uri}")
    private String issuerUri;

    @Value("${app.security.audience}")
    private String audience;

    @Value("${app.security.cors-allowed-origins:http://localhost:4200}")
    private String[] corsAllowedOrigins;

    // Emails separados por coma (ver .env.example). El resto de usuarios autenticados es INVITADO.
    @Value("${app.security.roles.admin:}")
    private String rolesAdmin;

    @Value("${app.security.roles.trabajador:}")
    private String rolesTrabajador;

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CorsConfigurationSource corsConfigurationSource,
            JwtDecoder jwtDecoder
    ) throws Exception {

        AuthenticationEntryPoint unauthorized =
                new HttpStatusEntryPoint(
                        org.springframework.http.HttpStatus.UNAUTHORIZED
                );

                return http
                // API stateless con JWT en el header Authorization (sin cookies de sesión),
                // por lo que CSRF no aplica.
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .exceptionHandling(exception ->
                        exception.authenticationEntryPoint(unauthorized)
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/h2-console/**").permitAll()
                        .requestMatchers("/api/public/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        // Catálogo de consulta pública: se puede explorar sin iniciar sesión.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/libros/**",
                                "/api/autores/**",
                                "/api/categorias/**"
                        ).permitAll()
                        // ---- Autorización por rol (ADMIN > TRABAJADOR > INVITADO). El orden importa:
                        // gana la primera regla que coincide. Las mismas reglas aplica el gateway.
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
                        .anyRequest().authenticated()
                )
                .headers(headers -> headers
                        .frameOptions(frame -> frame.sameOrigin())
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(unauthorized)
                        .jwt(jwt -> jwt
                                .decoder(jwtDecoder)
                                .jwtAuthenticationConverter(jwtAuthenticationConverter())
                        )
                )
                .build();
        }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(List.of(corsAllowedOrigins));

        configuration.setAllowedMethods(List.of(
                "GET",
                "POST",
                "PUT",
                "PATCH",
                "DELETE",
                "OPTIONS"
        ));

        configuration.setAllowedHeaders(List.of(
                "Authorization",
                "Content-Type",
                "Accept"
        ));

        configuration.setExposedHeaders(List.of("Location"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/api/**", configuration);
        source.registerCorsConfiguration("/h2-console/**", configuration);

        return source;
    }

    @Bean
    JwtDecoder jwtDecoder() {
        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();

        OAuth2TokenValidator<Jwt> issuerValidator =
                JwtValidators.createDefaultWithIssuer(issuerUri);

        OAuth2TokenValidator<Jwt> audienceValidator =
                new JwtClaimValidator<List<String>>(
                        JwtClaimNames.AUD,
                        aud -> aud != null && aud.contains(audience)
                );

        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        issuerValidator,
                        audienceValidator
                )
        );

        return decoder;
    }

    /**
     * El nombre del usuario autenticado (auditoría, Kafka) es el email del token de Firebase;
     * si el proveedor no entrega email se usa el "sub" (UID). Los roles salen del email.
     */
    private Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter() {
        RolesUsuario roles = new RolesUsuario(rolesAdmin, rolesTrabajador);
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