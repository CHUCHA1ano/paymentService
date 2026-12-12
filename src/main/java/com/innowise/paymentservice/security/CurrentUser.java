package com.innowise.paymentservice.security;

import com.innowise.paymentservice.exception.MissingClaimException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.UUID;

/**
 * Reads the authenticated user from the JWT. authService emits the user id in
 * the {@code user_id} claim; the standard {@code sub} claim is used as a
 * fallback so tokens issued without the custom claim still work.
 */
public final class CurrentUser {

    private static final String USER_ID_CLAIM = "user_id";

    private CurrentUser() {
    }

    public static UUID userId(Authentication authentication) {
        UUID userId = userIdOrNull(authentication);
        if (userId == null) {
            throw new MissingClaimException("The access token does not contain a valid user_id claim");
        }
        return userId;
    }

    public static UUID userIdOrNull(Authentication authentication) {
        if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
            String claim = jwtAuthentication.getToken().getClaimAsString(USER_ID_CLAIM);
            if (claim == null || claim.isBlank()) {
                claim = jwtAuthentication.getToken().getSubject();
            }
            if (claim != null && !claim.isBlank()) {
                try {
                    return UUID.fromString(claim);
                } catch (IllegalArgumentException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    public static boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }
}
