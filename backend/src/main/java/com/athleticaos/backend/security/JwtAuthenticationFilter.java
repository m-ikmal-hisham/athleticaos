package com.athleticaos.backend.security;

import com.athleticaos.backend.utils.CookieUtils;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.SecurityException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final CookieUtils cookieUtils;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        final String authHeader = request.getHeader("Authorization");
        final String jwt;
        final boolean fromCookie;
        if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)) {
            jwt = authHeader.substring(BEARER_PREFIX.length());
            fromCookie = false;
        } else {
            jwt = readAuthCookie(request);
            fromCookie = jwt != null;
        }

        if (jwt == null) {
            filterChain.doFilter(request, response);
            return;
        }

        // An expired, malformed, wrongly-signed or orphaned token means "signed out", never a 500:
        // public endpoints keep working and protected ones get the normal unauthenticated response.
        try {
            final String userEmail = jwtService.extractUsername(jwt);
            if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                UserDetails userDetails = this.userDetailsService.loadUserByUsername(userEmail);
                if (jwtService.isTokenValid(jwt, userDetails)
                        && isAccountUsable(userDetails)
                        && !issuedBeforePasswordChange(jwt, userDetails)) {
                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            userDetails,
                            null,
                            userDetails.getAuthorities());
                    authToken.setDetails(
                            new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                } else if (fromCookie) {
                    log.info("Session ended: reason={}", refusalReason(jwt, userDetails));
                    clearAuthCookie(response);
                }
            }
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException e) {
            log.warn("Ignoring invalid JWT from {}: reason={}", fromCookie ? "cookie" : "header", reasonFor(e));
            SecurityContextHolder.clearContext();
            if (fromCookie) {
                clearAuthCookie(response);
            }
        }
        filterChain.doFilter(request, response);
    }

    private static String readAuthCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (CookieUtils.COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private void clearAuthCookie(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookieUtils.cleanSessionCookie().toString());
    }

    private static String reasonFor(Exception e) {
        if (e instanceof ExpiredJwtException) {
            return "expired";
        }
        // Covers io.jsonwebtoken.security.SignatureException (wrong signing key / tampered token)
        if (e instanceof SecurityException) {
            return "signature";
        }
        if (e instanceof MalformedJwtException || e instanceof UnsupportedJwtException
                || e instanceof IllegalArgumentException) {
            return "malformed";
        }
        if (e instanceof UsernameNotFoundException) {
            return "unknown-user";
        }
        return "invalid";
    }

    private String refusalReason(String jwt, UserDetails userDetails) {
        if (!isAccountUsable(userDetails)) {
            return "account-unavailable";
        }
        if (issuedBeforePasswordChange(jwt, userDetails)) {
            return "password-changed";
        }
        if (!jwtService.isGenerationValid(jwt)) {
            return "server-restart";
        }
        return "invalid";
    }

    // Deactivated users and users with a pending forced password change get no authenticated
    // access, even with an otherwise-valid token.
    private boolean isAccountUsable(UserDetails userDetails) {
        return userDetails.isEnabled() && userDetails.isAccountNonLocked() && userDetails.isCredentialsNonExpired();
    }

    // A password change or admin reset revokes every token issued before it.
    private boolean issuedBeforePasswordChange(String jwt, UserDetails userDetails) {
        if (!(userDetails instanceof AthleticaUserDetails details) || details.getPasswordChangedAt() == null) {
            return false;
        }
        java.util.Date issuedAt = jwtService.extractIssuedAt(jwt);
        if (issuedAt == null) {
            return true;
        }
        java.time.Instant changedAt = details.getPasswordChangedAt()
                .atZone(java.time.ZoneId.systemDefault()).toInstant();
        return issuedAt.toInstant().isBefore(changedAt);
    }
}
