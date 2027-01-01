package com.athleticaos.backend.controllers;

import com.athleticaos.backend.dtos.auth.AuthResponse;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.AuthService;
import com.athleticaos.backend.services.LoginAttemptService;
import com.athleticaos.backend.services.UserService;
import com.athleticaos.backend.utils.CookieUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthenticationController.class)
@Import({SecurityConfig.class, LoginAttemptService.class})
@SuppressWarnings("null")
class AuthenticationControllerPasswordTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LoginAttemptService loginAttemptService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private CookieUtils cookieUtils;

    @MockitoBean
    private com.athleticaos.backend.security.JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @org.junit.jupiter.api.BeforeEach
    void setUp() throws Exception {
        loginAttemptService.clear();
        when(cookieUtils.createSessionCookie(anyString()))
                .thenReturn(ResponseCookie.from("athos_auth", "jwt-token").path("/").build());
        org.mockito.Mockito.doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void loginWithCredentialsExpiredReturns403WithPasswordChangeRequired() throws Exception {
        when(authService.login(any(), any()))
                .thenThrow(new CredentialsExpiredException("Password change required"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"Violet-Kettle-Harbour-58\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("PASSWORD_CHANGE_REQUIRED")))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void changePasswordIsReachableUnauthenticated() throws Exception {
        // change-password is permitAll — an unauthenticated request should not get 401/403 from the security chain
        when(authService.changePassword(any(), any()))
                .thenThrow(new BadCredentialsException("Invalid credentials"));

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"currentPassword\":\"Wrong-Guess-Value-12\",\"newPassword\":\"Violet-Kettle-Harbour-58\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", is("Invalid email or password")));
    }

    @Test
    void changePasswordWithPolicyViolationReturns400() throws Exception {
        when(authService.changePassword(any(), any()))
                .thenThrow(new IllegalArgumentException("Password must be at least 12 characters"));

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"currentPassword\":\"Correct-Pass-Value-99\",\"newPassword\":\"short\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tenFailedLoginsForOneEmailAcrossDifferentIpsBlockEvenCorrectPassword() throws Exception {
        when(authService.login(any(), any()))
                .thenThrow(new BadCredentialsException("Invalid credentials"));

        for (int i = 1; i <= 9; i++) {
            String ip = "10.0.0." + i;
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(r -> { r.setRemoteAddr(ip); return r; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"victim@example.com\",\"password\":\"Wrong-Password-1\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message", is("Invalid email or password")));
        }

        // 10th failure from a 10th IP triggers email block with neutral 423 message
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(r -> { r.setRemoteAddr("10.0.0.10"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"VICTIM@EXAMPLE.COM\",\"password\":\"Wrong-Password-1\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.remainingMinutes", is(15)))
                .andExpect(jsonPath("$.message", is("Too many failed sign-in attempts. Please try again in 15 minute(s).")));

        // 11th request with a valid password from a fresh IP is still refused before calling authService.login
        reset(authService);
        when(authService.login(any(), any()))
                .thenReturn(AuthResponse.builder().token("valid-token").build());

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(r -> { r.setRemoteAddr("10.0.0.11"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"victim@example.com\",\"password\":\"Correct-Password-1\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.remainingMinutes", is(15)))
                .andExpect(jsonPath("$.message", is("Too many failed sign-in attempts. Please try again in 15 minute(s).")));

        verify(authService, times(0)).login(any(), any());
    }

    @Test
    void unknownEmailBehavesSameAsRealAccount() throws Exception {
        when(authService.login(any(), any()))
                .thenThrow(new UsernameNotFoundException("User not found"));

        for (int i = 1; i <= 9; i++) {
            String ip = "10.0.1." + i;
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(r -> { r.setRemoteAddr(ip); return r; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"does-not-exist@example.com\",\"password\":\"Wrong-Password-1\"}"))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(r -> { r.setRemoteAddr("10.0.1.10"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"does-not-exist@example.com\",\"password\":\"Wrong-Password-1\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.remainingMinutes", is(15)))
                .andExpect(jsonPath("$.message", is("Too many failed sign-in attempts. Please try again in 15 minute(s).")));
    }

    @Test
    void fiveFailedLoginsFromSameIpBlockWithSameNeutral423Message() throws Exception {
        when(authService.login(any(), any()))
                .thenThrow(new BadCredentialsException("Invalid credentials"));

        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(r -> { r.setRemoteAddr("10.0.2.50"); return r; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"user" + i + "@example.com\",\"password\":\"Wrong-Password-1\"}"))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(r -> { r.setRemoteAddr("10.0.2.50"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user5@example.com\",\"password\":\"Wrong-Password-1\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.remainingMinutes", is(15)))
                .andExpect(jsonPath("$.message", is("Too many failed sign-in attempts. Please try again in 15 minute(s).")));
    }

    @Test
    void successfulLoginClearsBothIpAndEmailCounters() throws Exception {
        when(authService.login(any(), any()))
                .thenThrow(new BadCredentialsException("Invalid credentials"));

        // 9 failures on email from different IPs, with the last 4 on the same IP
        for (int i = 1; i <= 5; i++) {
            String ip = "10.0.3." + i;
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(r -> { r.setRemoteAddr(ip); return r; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"player@example.com\",\"password\":\"Wrong-Password-1\"}"))
                    .andExpect(status().isUnauthorized());
        }
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(r -> { r.setRemoteAddr("10.0.3.99"); return r; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"player@example.com\",\"password\":\"Wrong-Password-1\"}"))
                    .andExpect(status().isUnauthorized());
        }

        // Successful login clears both IP (10.0.3.99) and email (player@example.com) counters
        reset(authService);
        when(authService.login(any(), any()))
                .thenReturn(AuthResponse.builder().token("fresh-token").build());

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(r -> { r.setRemoteAddr("10.0.3.99"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"PLAYER@example.com\",\"password\":\"Correct-Password-1\"}"))
                .andExpect(status().isOk());

        // Subsequent single failure on the same IP and email is 401 (not 423)
        reset(authService);
        when(authService.login(any(), any()))
                .thenThrow(new BadCredentialsException("Invalid credentials"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(r -> { r.setRemoteAddr("10.0.3.99"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"player@example.com\",\"password\":\"Wrong-Password-1\"}"))
                .andExpect(status().isUnauthorized());
    }
}
