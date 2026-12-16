package com.biblioteca;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pruebas de la seguridad JWT (SecurityConfig): el filtro del resource server
 * debe dejar pasar solo las peticiones con un JWT válido.
 *
 *  - /api/public/**                          -> abierto (200 sin token)
 *  - GET /api/libros|autores|categorias      -> catálogo público (200 sin token)
 *  - resto de /api/** y escrituras del catálogo -> 401 sin token o con token inválido
 *  - /api/** con JWT                         -> 200/403 según el rol (jwt() simula un token
 *                                               validado por el IDaaS con las autoridades del rol)
 */
@SpringBootTest(properties = "app.kafka.enabled=false")
class SeguridadApiTests {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void healthEsPublico() throws Exception {
        mockMvc.perform(get("/api/public/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void catalogoPublicoSinTokenDevuelve200() throws Exception {
        mockMvc.perform(get("/api/libros")).andExpect(status().isOk());
        mockMvc.perform(get("/api/autores")).andExpect(status().isOk());
        mockMvc.perform(get("/api/categorias")).andExpect(status().isOk());
    }

    @Test
    void apiSinTokenDevuelve401() throws Exception {
        mockMvc.perform(get("/api/usuarios"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/prestamos"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/libros")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenMalFormadoDevuelve401() throws Exception {
        mockMvc.perform(get("/api/usuarios").header("Authorization", "Bearer esto-no-es-un-jwt"))
                .andExpect(status().isUnauthorized());
    }

    /** Token válido con los roles efectivos que asigna SecurityConfig según el email. */
    private static RequestPostProcessor conRol(String... roles) {
        SimpleGrantedAuthority[] autoridades = new SimpleGrantedAuthority[roles.length];
        for (int i = 0; i < roles.length; i++) {
            autoridades[i] = new SimpleGrantedAuthority("ROLE_" + roles[i]);
        }
        return jwt().authorities(autoridades);
    }

    @Test
    void apiConJwtValidoResponde200() throws Exception {
        mockMvc.perform(get("/api/usuarios").with(conRol("TRABAJADOR", "INVITADO")))
                .andExpect(status().isOk());
    }

    @Test
    void invitadoPuedeConsultarPeroNoModificar() throws Exception {
        mockMvc.perform(get("/api/prestamos").with(conRol("INVITADO")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/usuarios").with(conRol("INVITADO")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/libros").with(conRol("INVITADO"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void soloAdminEliminaYVeAuditoria() throws Exception {
        mockMvc.perform(delete("/api/libros/999999").with(conRol("TRABAJADOR", "INVITADO")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/auditoria").with(conRol("TRABAJADOR", "INVITADO")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/auditoria").with(conRol("ADMIN", "TRABAJADOR", "INVITADO")))
                .andExpect(status().isOk());
    }

    @Test
    void administracionDeMensajeriaExigeJwt() throws Exception {
        mockMvc.perform(get("/api/kafka/topics")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/rabbit/queues")).andExpect(status().isUnauthorized());
    }
}
