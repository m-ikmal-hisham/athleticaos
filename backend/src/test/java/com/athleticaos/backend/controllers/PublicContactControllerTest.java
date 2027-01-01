package com.athleticaos.backend.controllers;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.athleticaos.backend.dtos.contact.ContactRequest;
import com.athleticaos.backend.enums.ContactSubject;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.ContactRateLimiter;
import com.athleticaos.backend.services.ContactService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PublicContactController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PublicContactControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ContactService contactService;

    @MockitoBean
    private ContactRateLimiter contactRateLimiter;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @org.junit.jupiter.api.BeforeEach
    void setUp() throws Exception {
        org.mockito.Mockito.doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("Valid submission returns 202 Accepted with {\"status\":\"received\"}")
    void submitContact_validPayload_returns202() throws Exception {
        when(contactRateLimiter.tryAcquire(anyString())).thenReturn(true);

        ContactRequest request = ContactRequest.builder()
                .name("Alex Wong")
                .email("alex@example.com")
                .organisation("Rugby Union")
                .subject(ContactSubject.PARTNERSHIP)
                .message("Inquiring about tournament integration partnership.")
                .build();

        mockMvc.perform(post("/api/public/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("received"));

        verify(contactService).processContactMessage(any(ContactRequest.class));
    }

    @Test
    @DisplayName("Rate limited request returns 429 with expected message")
    void submitContact_rateLimited_returns429() throws Exception {
        when(contactRateLimiter.tryAcquire(anyString())).thenReturn(false);

        ContactRequest request = ContactRequest.builder()
                .name("Alex Wong")
                .email("alex@example.com")
                .subject(ContactSubject.GENERAL)
                .message("General enquiry about membership.")
                .build();

        mockMvc.perform(post("/api/public/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Too many messages. Please try again later."));

        verify(contactService, never()).processContactMessage(any());
    }

    @Test
    @DisplayName("Invalid payload returns 400 Bad Request via GlobalExceptionHandler")
    void submitContact_invalidPayload_returns400() throws Exception {
        ContactRequest invalid = ContactRequest.builder()
                .name("A") // min 2
                .email("not-an-email") // invalid email
                .subject(null) // required
                .message("short") // min 10
                .build();

        mockMvc.perform(post("/api/public/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").exists());

        verify(contactService, never()).processContactMessage(any());
    }

    @Test
    @DisplayName("Honeypot filled returns 202 without calling contactService and logs WARN with IP only")
    void submitContact_honeypotFilled_returns202WithoutCallingService() throws Exception {
        when(contactRateLimiter.tryAcquire("10.0.9.42")).thenReturn(true);

        Logger controllerLogger = (Logger) LoggerFactory.getLogger(PublicContactController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        controllerLogger.addAppender(appender);

        try {
            ContactRequest request = ContactRequest.builder()
                    .name("Spam Bot Name")
                    .email("bot@spam.example")
                    .subject(ContactSubject.GENERAL)
                    .message("Buy cheap links from our automated bot!")
                    .website("https://spam.example")
                    .build();

            mockMvc.perform(post("/api/public/contact")
                            .with(r -> { r.setRemoteAddr("10.0.9.42"); return r; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("received"));

            verify(contactService, never()).processContactMessage(any());
            assertThat(appender.list).hasSize(1);
            ILoggingEvent event = appender.list.get(0);
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains("10.0.9.42")
                    .doesNotContain("bot@spam.example")
                    .doesNotContain("Spam Bot Name")
                    .doesNotContain("Buy cheap links");
        } finally {
            controllerLogger.detachAppender(appender);
        }
    }

    @Test
    @DisplayName("Honeypot empty or whitespace-only follows normal path and calls contactService")
    void submitContact_honeypotBlank_callsService() throws Exception {
        when(contactRateLimiter.tryAcquire(anyString())).thenReturn(true);

        ContactRequest request = ContactRequest.builder()
                .name("Alex Wong")
                .email("alex@example.com")
                .subject(ContactSubject.GENERAL)
                .message("Normal enquiry with blank honeypot.")
                .website("   ")
                .build();

        mockMvc.perform(post("/api/public/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("received"));

        verify(contactService).processContactMessage(any(ContactRequest.class));
    }

    @Test
    @DisplayName("Rate limit is checked before honeypot")
    void submitContact_honeypotFilledAndRateLimited_returns429() throws Exception {
        when(contactRateLimiter.tryAcquire("10.0.9.43")).thenReturn(false);

        ContactRequest request = ContactRequest.builder()
                .name("Spam Bot")
                .email("bot@spam.example")
                .subject(ContactSubject.GENERAL)
                .message("Automated spam hitting rate limit.")
                .website("https://spam.example")
                .build();

        mockMvc.perform(post("/api/public/contact")
                        .with(r -> { r.setRemoteAddr("10.0.9.43"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Too many messages. Please try again later."));

        verify(contactService, never()).processContactMessage(any());
    }

    @Test
    @DisplayName("Honeypot exceeding 200 characters returns 400 Bad Request")
    void submitContact_honeypotTooLong_returns400() throws Exception {
        ContactRequest request = ContactRequest.builder()
                .name("Alex Wong")
                .email("alex@example.com")
                .subject(ContactSubject.GENERAL)
                .message("Enquiry with oversized honeypot field.")
                .website("a".repeat(201))
                .build();

        mockMvc.perform(post("/api/public/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        verify(contactService, never()).processContactMessage(any());
    }
}
