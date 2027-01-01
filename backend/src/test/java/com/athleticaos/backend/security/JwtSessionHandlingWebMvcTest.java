package com.athleticaos.backend.security;

import com.athleticaos.backend.controllers.AuthenticationController;
import com.athleticaos.backend.dtos.auth.AuthResponse;
import com.athleticaos.backend.dtos.auth.LoginRequest;
import com.athleticaos.backend.dtos.user.UserRolesResponse;
import com.athleticaos.backend.entities.Role;
import com.athleticaos.backend.entities.User;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.services.AuthService;
import com.athleticaos.backend.services.LoginAttemptService;
import com.athleticaos.backend.services.TokenGenerationService;
import com.athleticaos.backend.services.UserService;
import com.athleticaos.backend.utils.CookieUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.security.Key;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end (MockMvc) check of the real JwtAuthenticationFilter + SecurityConfig: a bad session
 * token never causes a 500. Public endpoints keep working, protected ones answer the normal
 * unauthenticated 403, and a bad athos_auth cookie is cleared (never for a Bearer token).
 */
@WebMvcTest(AuthenticationController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, JwtService.class, CookieUtils.class,
        LoginAttemptService.class})
@TestPropertySource(properties = {
        "application.security.cookie.secure=true",
        "application.security.cookie.same-site=Lax"
})
@SuppressWarnings("null")
class JwtSessionHandlingWebMvcTest {

    private static final String EMAIL = "player@example.com";
    private static final String PUBLIC_URL = "/api/v1/auth/features";
    private static final String PROTECTED_URL = "/api/v1/auth/me/roles";
    private static final String OTHER_KEY = "6B5970404E635266556A586E3272357538782F413F4428472B4B625064536756";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;

    @MockitoBean private AuthService authService;
    @MockitoBean private UserService userService;
    @MockitoBean private UserDetailsService userDetailsService;
    @MockitoBean private TokenGenerationService tokenGenerationService;

    @Value("${application.security.jwt.secret-key}")
    private String secretKey;

    private User user;

    @BeforeEach
    void setUp() {
        when(tokenGenerationService.getCurrentGeneration()).thenReturn(1L);
        when(authService.isAccountEmailsEnabled()).thenReturn(false);
        user = buildUser(null);
        when(userDetailsService.loadUserByUsername(EMAIL)).thenReturn(new AthleticaUserDetails(user));
        when(userService.getCurrentUser()).thenReturn(user);
        when(userService.getUserRoles(user.getId()))
                .thenReturn(new UserRolesResponse(List.of("ROLE_PLAYER"), "ROLE_PLAYER"));
    }

    private static User buildUser(LocalDateTime passwordChangedAt) {
        Role role = Role.builder().id(1).name("ROLE_PLAYER").build();
        return User.builder()
                .id(UUID.randomUUID())
                .email(EMAIL)
                .passwordHash("$2a$04$fakehashvalue")
                .isActive(true)
                .mustChangePassword(false)
                .passwordChangedAt(passwordChangedAt)
                .roles(new HashSet<>(Collections.singleton(role)))
                .build();
    }

    // ==================== token builders ====================

    private Key key(String base64) {
        return Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64));
    }

    private String token(String signingKey, long expiresInMs) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .setClaims(Map.of("generation", 1L))
                .setSubject(EMAIL)
                .setIssuedAt(new Date(now - 60_000))
                .setExpiration(new Date(now + expiresInMs))
                .signWith(key(signingKey), SignatureAlgorithm.HS256)
                .compact();
    }

    private String expiredToken() {
        return token(secretKey, -30_000);
    }

    private String wrongSignatureToken() {
        return token(OTHER_KEY, 3_600_000);
    }

    private static final String MALFORMED_TOKEN = "not-a-jwt";

    private String validToken() {
        return jwtService.generateToken(new AthleticaUserDetails(user));
    }

    private static MockHttpServletRequestBuilder withCookie(MockHttpServletRequestBuilder builder, String token) {
        return builder.cookie(new Cookie(CookieUtils.COOKIE_NAME, token));
    }

    private static void assertCookieCleared(MvcResult result) {
        List<String> setCookies = result.getResponse().getHeaders("Set-Cookie");
        assertThat(setCookies).anySatisfy(c -> assertThat(c)
                .startsWith(CookieUtils.COOKIE_NAME + "=;")
                .contains("Max-Age=0").contains("Path=/").contains("Secure")
                .contains("HttpOnly").contains("SameSite=Lax"));
    }

    // ==================== public endpoint ====================

    private void assertPublicOkAndCookieCleared(String token) throws Exception {
        MvcResult result = mockMvc.perform(withCookie(get(PUBLIC_URL), token))
                .andExpect(status().isOk())
                .andReturn();
        assertCookieCleared(result);
    }

    @Test
    void expiredCookieOnPublicGetReturns200AndClearsCookie() throws Exception {
        assertPublicOkAndCookieCleared(expiredToken());
    }

    @Test
    void malformedCookieOnPublicGetReturns200AndClearsCookie() throws Exception {
        assertPublicOkAndCookieCleared(MALFORMED_TOKEN);
    }

    @Test
    void wrongSignatureCookieOnPublicGetReturns200AndClearsCookie() throws Exception {
        assertPublicOkAndCookieCleared(wrongSignatureToken());
    }

    @Test
    void deletedUserCookieOnPublicGetReturns200AndClearsCookie() throws Exception {
        when(userDetailsService.loadUserByUsername(EMAIL)).thenThrow(new UsernameNotFoundException("deleted"));
        assertPublicOkAndCookieCleared(validToken());
    }

    // ==================== login ====================

    @Test
    void expiredCookieDoesNotBlockLoginAndFreshCookieIsSet() throws Exception {
        when(authService.login(any(LoginRequest.class), any()))
                .thenReturn(AuthResponse.builder().token("fresh.jwt.token").build());

        MvcResult result = mockMvc.perform(withCookie(post("/api/v1/auth/login"), expiredToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(EMAIL, "Violet-Kettle-Harbour-58"))))
                .andExpect(status().isOk())
                .andReturn();

        List<String> setCookies = result.getResponse().getHeaders("Set-Cookie");
        assertThat(setCookies).anySatisfy(c -> assertThat(c)
                .startsWith(CookieUtils.COOKIE_NAME + "=fresh.jwt.token")
                .doesNotContain("Max-Age=0"));
        // The fresh cookie must be the last one so the browser keeps it over the clearing one
        assertThat(setCookies.get(setCookies.size() - 1)).startsWith(CookieUtils.COOKIE_NAME + "=fresh.jwt.token");
    }

    // ==================== protected endpoint ====================

    private void assertProtectedForbiddenAndCookieCleared(String token) throws Exception {
        MvcResult result = mockMvc.perform(withCookie(get(PROTECTED_URL), token))
                .andExpect(status().isForbidden())
                .andReturn();
        assertCookieCleared(result);
    }

    @Test
    void expiredCookieOnProtectedReturns403AndClearsCookie() throws Exception {
        assertProtectedForbiddenAndCookieCleared(expiredToken());
    }

    @Test
    void malformedCookieOnProtectedReturns403AndClearsCookie() throws Exception {
        assertProtectedForbiddenAndCookieCleared(MALFORMED_TOKEN);
    }

    @Test
    void wrongSignatureCookieOnProtectedReturns403AndClearsCookie() throws Exception {
        assertProtectedForbiddenAndCookieCleared(wrongSignatureToken());
    }

    @Test
    void revokedCookieTokenOnProtectedReturns403AndClearsCookie() throws Exception {
        String token = validToken();
        // Password changed after the token was issued: the token is revoked
        when(userDetailsService.loadUserByUsername(EMAIL))
                .thenReturn(new AthleticaUserDetails(buildUser(LocalDateTime.now().plusMinutes(5))));
        assertProtectedForbiddenAndCookieCleared(token);
    }

    private void assertBearerForbiddenWithoutSetCookie(String token) throws Exception {
        MvcResult result = mockMvc.perform(get(PROTECTED_URL).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andReturn();
        assertThat(result.getResponse().getHeaders("Set-Cookie")).isEmpty();
    }

    @Test
    void expiredBearerOnProtectedReturns403WithoutSetCookie() throws Exception {
        assertBearerForbiddenWithoutSetCookie(expiredToken());
    }

    @Test
    void malformedBearerOnProtectedReturns403WithoutSetCookie() throws Exception {
        assertBearerForbiddenWithoutSetCookie(MALFORMED_TOKEN);
    }

    @Test
    void wrongSignatureBearerOnProtectedReturns403WithoutSetCookie() throws Exception {
        assertBearerForbiddenWithoutSetCookie(wrongSignatureToken());
    }

    // ==================== valid token: unchanged ====================

    @Test
    void validCookieOnProtectedIsAuthenticated() throws Exception {
        MvcResult result = mockMvc.perform(withCookie(get(PROTECTED_URL), validToken()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getHeaders("Set-Cookie")).isEmpty();
    }

    @Test
    void validBearerOnProtectedIsAuthenticated() throws Exception {
        mockMvc.perform(get(PROTECTED_URL).header("Authorization", "Bearer " + validToken()))
                .andExpect(status().isOk());
    }
}
