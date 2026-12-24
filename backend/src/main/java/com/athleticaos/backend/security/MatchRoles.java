package com.athleticaos.backend.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import java.util.Set;

public final class MatchRoles {

    private MatchRoles() {}

    public static final String ROLE_SUPER_ADMIN = "ROLE_SUPER_ADMIN";
    public static final String ROLE_ORG_ADMIN = "ROLE_ORG_ADMIN";
    public static final String ROLE_CLUB_ADMIN = "ROLE_CLUB_ADMIN";

    public static final Set<String> MATCH_WRITE_AUTHORITIES = Set.of(
            ROLE_SUPER_ADMIN,
            ROLE_ORG_ADMIN,
            ROLE_CLUB_ADMIN
    );

    public static final String MATCH_WRITE =
            "hasAnyAuthority('" + ROLE_SUPER_ADMIN + "','" + ROLE_ORG_ADMIN + "','" + ROLE_CLUB_ADMIN + "')";

    public static final String OPERATIONS_VIEW = MATCH_WRITE;

    public static boolean hasMatchWriteAuthority(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || authentication.getAuthorities() == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(MATCH_WRITE_AUTHORITIES::contains);
    }
}
