package com.innowise.paymentservice.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeycloakRoleConverterTest {

    private final KeycloakRoleConverter converter = new KeycloakRoleConverter();

    private static Jwt jwtWithRole(Object role) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("role", role)
                .build();
    }

    @Test
    void mapsRoleClaimToSpringAuthority() {
        Collection<GrantedAuthority> authorities = converter.convert(jwtWithRole("ADMIN"));

        assertEquals(1, authorities.size());
        assertEquals("ROLE_ADMIN", authorities.iterator().next().getAuthority());
    }

    @Test
    void returnsNoAuthoritiesWhenRoleClaimIsMissing() {
        Collection<GrantedAuthority> authorities = converter.convert(
                Jwt.withTokenValue("token").header("alg", "none")
                        .claim("sub", "user-1").build());

        assertTrue(authorities.isEmpty());
    }
}
