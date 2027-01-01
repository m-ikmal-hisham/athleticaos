package com.athleticaos.backend.security;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.athleticaos.backend.entities.Role;
import com.athleticaos.backend.entities.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import com.athleticaos.backend.utils.CookieUtils;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("null")
class JwtAuthenticationFilterTest {

    private static final String TOKEN = "test.jwt.token";
    private static final String EMAIL = "player@example.com";

    @Mock private JwtService jwtService;
    @Mock private UserDetailsService userDetailsService;
    @Mock private FilterChain filterChain;

    private JwtAuthenticationFilter filter;
    private Logger filterLogger;
    private ListAppender<ILoggingEvent> logAppender;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        CookieUtils cookieUtils = new CookieUtils();
        ReflectionTestUtils.setField(cookieUtils, "isCookieSecure", true);
        ReflectionTestUtils.setField(cookieUtils, "sameSitePolicy", "Lax");
        filter = new JwtAuthenticationFilter(jwtService, userDetailsService, cookieUtils);
        request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + TOKEN);
        response = new MockHttpServletResponse();

        filterLogger = (Logger) LoggerFactory.getLogger(JwtAuthenticationFilter.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        filterLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        filterLogger.detachAppender(logAppender);
    }

    private AthleticaUserDetails activeUserDetails(boolean mustChangePassword, LocalDateTime passwordChangedAt) {
        Role role = Role.builder().id(1).name("ROLE_PLAYER").build();
        User user = User.builder()
                .id(UUID.randomUUID())
                .email(EMAIL)
                .passwordHash("$2a$04$fakehashvalue")
                .isActive(true)
                .mustChangePassword(mustChangePassword)
                .passwordChangedAt(passwordChangedAt)
                .roles(new HashSet<>(Collections.singleton(role)))
                .build();
        return new AthleticaUserDetails(user);
    }

    private AthleticaUserDetails disabledUserDetails() {
        Role role = Role.builder().id(1).name("ROLE_PLAYER").build();
        User user = User.builder()
                .id(UUID.randomUUID())
                .email(EMAIL)
                .passwordHash("$2a$04$fakehashvalue")
                .isActive(false)
                .mustChangePassword(false)
                .roles(new HashSet<>(Collections.singleton(role)))
                .build();
        return new AthleticaUserDetails(user);
    }

    @Test
    void setsAuthenticationForActiveUserWithValidToken() throws ServletException, IOException {
        AthleticaUserDetails details = activeUserDetails(false, null);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo(EMAIL);
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doesNotSetAuthenticationWhenUserIsDisabled() throws ServletException, IOException {
        AthleticaUserDetails details = disabledUserDetails();
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doesNotSetAuthenticationWhenMustChangePassword() throws ServletException, IOException {
        AthleticaUserDetails details = activeUserDetails(true, null);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doesNotSetAuthenticationWhenTokenIssuedBeforePasswordChange() throws ServletException, IOException {
        LocalDateTime changedAt = LocalDateTime.of(2026, 1, 15, 12, 0, 0);
        AthleticaUserDetails details = activeUserDetails(false, changedAt);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);
        // Token issued before the password was changed
        when(jwtService.extractIssuedAt(TOKEN)).thenReturn(
                Date.from(changedAt.minusHours(1).atZone(java.time.ZoneId.systemDefault()).toInstant()));

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void setsAuthenticationWhenTokenIssuedAfterPasswordChange() throws ServletException, IOException {
        LocalDateTime changedAt = LocalDateTime.of(2026, 1, 15, 12, 0, 0);
        AthleticaUserDetails details = activeUserDetails(false, changedAt);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);
        // Token issued after the password was changed
        when(jwtService.extractIssuedAt(TOKEN)).thenReturn(
                Date.from(changedAt.plusHours(1).atZone(java.time.ZoneId.systemDefault()).toInstant()));

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        verify(filterChain).doFilter(request, response);
    }

    // ==================== invalid tokens are "signed out", never a 500 ====================

    private MockHttpServletRequest cookieRequest() {
        MockHttpServletRequest cookieRequest = new MockHttpServletRequest();
        cookieRequest.setCookies(new jakarta.servlet.http.Cookie(CookieUtils.COOKIE_NAME, TOKEN));
        return cookieRequest;
    }

    private void assertCookieCleared() {
        String setCookie = response.getHeader("Set-Cookie");
        assertThat(setCookie).isNotNull();
        assertThat(setCookie).startsWith(CookieUtils.COOKIE_NAME + "=;");
        assertThat(setCookie).contains("Max-Age=0").contains("Path=/").contains("Secure")
                .contains("HttpOnly").contains("SameSite=Lax");
        assertThat(setCookie).doesNotContain(TOKEN);
    }

    private void runWithCookie(RuntimeException parseFailure) throws ServletException, IOException {
        request = cookieRequest();
        when(jwtService.extractUsername(TOKEN)).thenThrow(parseFailure);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertCookieCleared();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void expiredCookieTokenIsIgnoredAndCookieCleared() throws ServletException, IOException {
        runWithCookie(new ExpiredJwtException(null, null, "expired"));
    }

    @Test
    void malformedCookieTokenIsIgnoredAndCookieCleared() throws ServletException, IOException {
        runWithCookie(new MalformedJwtException("malformed"));
    }

    @Test
    void wrongSignatureCookieTokenIsIgnoredAndCookieCleared() throws ServletException, IOException {
        runWithCookie(new SignatureException("bad signature"));
    }

    @Test
    void emptyCookieTokenIsIgnoredAndCookieCleared() throws ServletException, IOException {
        runWithCookie(new IllegalArgumentException("empty"));
    }

    @Test
    void cookieTokenForDeletedUserIsIgnoredAndCookieCleared() throws ServletException, IOException {
        request = cookieRequest();
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenThrow(new UsernameNotFoundException("gone"));

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertCookieCleared();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void refusedCookieTokenClearsCookie() throws ServletException, IOException {
        request = cookieRequest();
        AthleticaUserDetails details = disabledUserDetails();
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertCookieCleared();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void expiredBearerTokenIsIgnoredWithoutSetCookie() throws ServletException, IOException {
        when(jwtService.extractUsername(TOKEN)).thenThrow(new ExpiredJwtException(null, null, "expired"));

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(response.getHeader("Set-Cookie")).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void refusedBearerTokenDoesNotSetCookie() throws ServletException, IOException {
        AthleticaUserDetails details = activeUserDetails(false, null);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(false);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(response.getHeader("Set-Cookie")).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void validCookieTokenAuthenticatesWithoutSetCookie() throws ServletException, IOException {
        request = cookieRequest();
        AthleticaUserDetails details = activeUserDetails(false, null);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo(EMAIL);
        assertThat(response.getHeader("Set-Cookie")).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void noTokenSkipsJwtProcessing() throws ServletException, IOException {
        request = new MockHttpServletRequest();

        filter.doFilterInternal(request, response, filterChain);

        verify(jwtService, never()).extractUsername(org.mockito.ArgumentMatchers.anyString());
        assertThat(response.getHeader("Set-Cookie")).isNull();
        assertThat(logAppender.list).isEmpty();
        verify(filterChain).doFilter(request, response);
    }

    // ==================== session-ended logging ====================

    private void assertNoPersonalDetailsInLog(String message, UUID userId) {
        assertThat(message)
                .doesNotContain(EMAIL)
                .doesNotContain(TOKEN)
                .doesNotContain(CookieUtils.COOKIE_NAME)
                .doesNotContain("127.0.0.1");
        if (userId != null) {
            assertThat(message).doesNotContain(userId.toString());
        }
    }

    private void assertSingleInfoReason(String expectedReason, UUID userId) {
        assertThat(logAppender.list).hasSize(1);
        ILoggingEvent event = logAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.INFO);
        assertThat(event.getFormattedMessage()).isEqualTo("Session ended: reason=" + expectedReason);
        assertNoPersonalDetailsInLog(event.getFormattedMessage(), userId);
    }

    @Test
    void logsServerRestartWhenCookieGenerationIsOld() throws ServletException, IOException {
        request = cookieRequest();
        request.setRemoteAddr("10.0.0.55");
        AthleticaUserDetails details = activeUserDetails(false, null);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(false);
        when(jwtService.isGenerationValid(TOKEN)).thenReturn(false);

        filter.doFilterInternal(request, response, filterChain);

        assertCookieCleared();
        assertSingleInfoReason("server-restart", null);
        assertThat(logAppender.list.get(0).getFormattedMessage()).doesNotContain("10.0.0.55");
    }

    @Test
    void logsPasswordChangedWhenCookieIssuedBeforePasswordChange() throws ServletException, IOException {
        request = cookieRequest();
        LocalDateTime changedAt = LocalDateTime.of(2026, 1, 15, 12, 0, 0);
        AthleticaUserDetails details = activeUserDetails(false, changedAt);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);
        when(jwtService.extractIssuedAt(TOKEN)).thenReturn(
                Date.from(changedAt.minusHours(1).atZone(java.time.ZoneId.systemDefault()).toInstant()));

        filter.doFilterInternal(request, response, filterChain);

        assertCookieCleared();
        assertSingleInfoReason("password-changed", null);
    }

    @Test
    void logsAccountUnavailableForInactiveLockedAndMustChangePasswordAccounts() throws ServletException, IOException {
        // Inactive
        request = cookieRequest();
        AthleticaUserDetails disabled = disabledUserDetails();
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(disabled);
        when(jwtService.isTokenValid(TOKEN, disabled)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);
        assertSingleInfoReason("account-unavailable", null);

        // Must change password
        logAppender.list.clear();
        response = new MockHttpServletResponse();
        request = cookieRequest();
        AthleticaUserDetails mustChange = activeUserDetails(true, null);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(mustChange);
        when(jwtService.isTokenValid(TOKEN, mustChange)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);
        assertSingleInfoReason("account-unavailable", null);

        // Locked account
        logAppender.list.clear();
        response = new MockHttpServletResponse();
        request = cookieRequest();
        UserDetails locked = org.springframework.security.core.userdetails.User
                .withUsername(EMAIL)
                .password("unused")
                .authorities("ROLE_PLAYER")
                .accountLocked(true)
                .build();
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(locked);
        when(jwtService.isTokenValid(TOKEN, locked)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);
        assertSingleInfoReason("account-unavailable", null);
    }

    @Test
    void precedenceUsesAccountUnavailableBeforePasswordChangedAndServerRestart() throws ServletException, IOException {
        request = cookieRequest();
        LocalDateTime changedAt = LocalDateTime.of(2026, 1, 15, 12, 0, 0);
        UUID userId = UUID.randomUUID();
        Role role = Role.builder().id(1).name("ROLE_PLAYER").build();
        User user = User.builder()
                .id(userId)
                .email(EMAIL)
                .passwordHash("$2a$04$fakehashvalue")
                .isActive(false)
                .mustChangePassword(true)
                .passwordChangedAt(changedAt)
                .roles(new HashSet<>(Collections.singleton(role)))
                .build();
        AthleticaUserDetails details = new AthleticaUserDetails(user);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(false);

        filter.doFilterInternal(request, response, filterChain);

        assertCookieCleared();
        assertSingleInfoReason("account-unavailable", userId);
    }

    @Test
    void precedenceUsesPasswordChangedBeforeServerRestart() throws ServletException, IOException {
        request = cookieRequest();
        LocalDateTime changedAt = LocalDateTime.of(2026, 1, 15, 12, 0, 0);
        AthleticaUserDetails details = activeUserDetails(false, changedAt);
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(false);
        when(jwtService.extractIssuedAt(TOKEN)).thenReturn(
                Date.from(changedAt.minusHours(1).atZone(java.time.ZoneId.systemDefault()).toInstant()));

        filter.doFilterInternal(request, response, filterChain);

        assertCookieCleared();
        assertSingleInfoReason("password-changed", null);
    }

    @Test
    void parseFailureLogsSingleExistingWarnWithoutExtraInfoLine() throws ServletException, IOException {
        request = cookieRequest();
        when(jwtService.extractUsername(TOKEN)).thenThrow(new ExpiredJwtException(null, null, "expired"));

        filter.doFilterInternal(request, response, filterChain);

        assertThat(logAppender.list).hasSize(1);
        ILoggingEvent event = logAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage()).isEqualTo("Ignoring invalid JWT from cookie: reason=expired");
        assertNoPersonalDetailsInLog(event.getFormattedMessage(), null);
    }

    @Test
    void refusedBearerTokenDoesNotLogSessionEnded() throws ServletException, IOException {
        AthleticaUserDetails details = disabledUserDetails();
        when(jwtService.extractUsername(TOKEN)).thenReturn(EMAIL);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(details);
        when(jwtService.isTokenValid(TOKEN, details)).thenReturn(true);

        filter.doFilterInternal(request, response, filterChain);

        assertThat(logAppender.list).isEmpty();
    }
}
