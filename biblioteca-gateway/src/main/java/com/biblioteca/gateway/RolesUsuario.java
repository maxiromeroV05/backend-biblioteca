package com.biblioteca.gateway;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Asigna el rol de la aplicación a partir del email del JWT de Firebase.
 * Las listas vienen del entorno (ROLES_ADMIN, ROLES_TRABAJADOR); cualquier otro
 * usuario autenticado es INVITADO. Los roles son acumulativos: ADMIN también tiene
 * TRABAJADOR e INVITADO, así cada regla exige solo el rol mínimo.
 */
public final class RolesUsuario {

    public static final String ADMIN = "ADMIN";
    public static final String TRABAJADOR = "TRABAJADOR";
    public static final String INVITADO = "INVITADO";

    private final Set<String> admins;
    private final Set<String> trabajadores;

    public RolesUsuario(String admins, String trabajadores) {
        this.admins = normalizar(admins);
        this.trabajadores = normalizar(trabajadores);
    }

    /** Rol principal del usuario. */
    public String rol(String email) {
        String e = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (admins.contains(e)) {
            return ADMIN;
        }
        if (trabajadores.contains(e)) {
            return TRABAJADOR;
        }
        return INVITADO;
    }

    /** Roles efectivos (acumulativos), sin el prefijo ROLE_. */
    public List<String> rolesEfectivos(String email) {
        return switch (rol(email)) {
            case ADMIN -> List.of(ADMIN, TRABAJADOR, INVITADO);
            case TRABAJADOR -> List.of(TRABAJADOR, INVITADO);
            default -> List.of(INVITADO);
        };
    }

    private static Set<String> normalizar(String lista) {
        if (lista == null || lista.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(lista.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }
}
