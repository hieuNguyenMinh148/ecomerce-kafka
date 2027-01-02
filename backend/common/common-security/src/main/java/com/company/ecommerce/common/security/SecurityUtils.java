package com.company.ecommerce.common.security;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    /** The JWT subject (user id) of the current request, if authenticated. */
    public static Optional<String> currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            return Optional.empty();
        }
        return Optional.ofNullable(authentication.getName());
    }

    /** The current user id, or an authentication failure (answered as 401 by the security filter chain). */
    public static UUID requireUserId() {
        String id = currentUserId()
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Not authenticated"));
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new AuthenticationCredentialsNotFoundException("Token subject is not a user id");
        }
    }

    public static boolean hasAuthority(String authority) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(authority));
    }
}
