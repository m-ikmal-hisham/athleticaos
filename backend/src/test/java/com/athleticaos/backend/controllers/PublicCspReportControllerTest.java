package com.athleticaos.backend.controllers;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.CspReportRateLimiter;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PublicCspReportController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PublicCspReportControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CspReportRateLimiter rateLimiter;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private Logger controllerLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() throws Exception {
        doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());

        when(rateLimiter.isRateLimited(anyString())).thenReturn(false);
        when(rateLimiter.tryAcquire(anyString())).thenReturn(true);

        controllerLogger = (Logger) LoggerFactory.getLogger(PublicCspReportController.class);
        appender = new ListAppender<>();
        appender.start();
        controllerLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        controllerLogger.detachAppender(appender);
    }

    @Test
    @DisplayName("Legacy application/csp-report format parses, returns 204, logs 1 WARN line without IP/cookies/headers/body")
    void legacyCspReport_parsesAndLogsSanitisedLine() throws Exception {
        String payload = """
                {
                  "csp-report": {
                    "document-uri": "https://www.athleticaos.com/login?token=secret123#section",
                    "effective-directive": "img-src",
                    "violated-directive": "img-src 'self'",
                    "blocked-uri": "https://upload.wikimedia.org/wikipedia/en/logo.png?size=large#hash",
                    "source-file": "https://www.athleticaos.com/assets/index.js?v=42#frag",
                    "line-number": 88,
                    "disposition": "report",
                    "original-policy": "SECRET_ORIGINAL_POLICY_TEXT"
                  }
                }
                """;

        mockMvc.perform(post("/api/public/csp-report")
                        .with(r -> { r.setRemoteAddr("203.0.113.77"); return r; })
                        .cookie(new Cookie("athos_session", "SUPER_SECRET_COOKIE"))
                        .header("X-Custom-Header", "SUPER_SECRET_HEADER")
                        .contentType("application/csp-report")
                        .content(payload))
                .andExpect(status().isNoContent());

        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        String msg = event.getFormattedMessage();
        assertThat(msg)
                .startsWith("CSP report:")
                .contains("directive=img-src")
                .contains("blocked=https://upload.wikimedia.org")
                .contains("document=/login")
                .contains("source=https://www.athleticaos.com/assets/index.js")
                .contains("line=88")
                .contains("disposition=report")
                .doesNotContain("token=secret123")
                .doesNotContain("#section")
                .doesNotContain("logo.png")
                .doesNotContain("?v=42")
                .doesNotContain("203.0.113.77")
                .doesNotContain("SUPER_SECRET_COOKIE")
                .doesNotContain("SUPER_SECRET_HEADER")
                .doesNotContain("SECRET_ORIGINAL_POLICY_TEXT");
    }

    @Test
    @DisplayName("Reporting API application/reports+json array with 2 reports logs 2 WARN lines")
    void reportingApiArray_logsTwoLines() throws Exception {
        String payload = """
                [
                  {
                    "type": "csp-violation",
                    "url": "https://www.athleticaos.com/tournaments?tab=live#top",
                    "body": {
                      "documentURL": "https://www.athleticaos.com/tournaments?tab=live#top",
                      "effectiveDirective": "script-src",
                      "blockedURL": "inline",
                      "sourceFile": "https://www.athleticaos.com/assets/app.js",
                      "lineNumber": 12,
                      "disposition": "report"
                    }
                  },
                  {
                    "type": "deprecation",
                    "body": { "id": "ignored" }
                  },
                  {
                    "type": "csp-violation",
                    "url": "https://www.athleticaos.com/contact?ref=home",
                    "body": {
                      "documentURL": "https://www.athleticaos.com/contact?ref=home",
                      "effectiveDirective": "script-src",
                      "blockedURL": "eval",
                      "sourceFile": "https://www.athleticaos.com/assets/vendor-forms.js",
                      "lineNumber": 229,
                      "disposition": "report"
                    }
                  }
                ]
                """;

        mockMvc.perform(post("/api/public/csp-report")
                        .contentType("application/reports+json")
                        .content(payload))
                .andExpect(status().isNoContent());

        assertThat(appender.list).hasSize(2);
        assertThat(appender.list.get(0).getFormattedMessage())
                .startsWith("CSP report:")
                .contains("directive=script-src")
                .contains("blocked=inline")
                .contains("document=/tournaments")
                .contains("line=12")
                .doesNotContain("tab=live")
                .doesNotContain("#top");
        assertThat(appender.list.get(1).getFormattedMessage())
                .startsWith("CSP report:")
                .contains("directive=script-src")
                .contains("blocked=eval")
                .contains("document=/contact")
                .contains("line=229")
                .doesNotContain("ref=home");
    }

    @Test
    @DisplayName("application/json Content-Type is accepted and data:/blob: blocked URIs reduce to keywords")
    void applicationJson_andBlockedKeywords() throws Exception {
        String payload = """
                {
                  "csp-report": {
                    "document-uri": "https://www.athleticaos.com/teams/1?foo=bar",
                    "violated-directive": "img-src",
                    "blocked-uri": "data:image/png;base64,iVBORw0KGgoAAAANSUhEUg==",
                    "disposition": "report"
                  }
                }
                """;

        mockMvc.perform(post("/api/public/csp-report")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isNoContent());

        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getFormattedMessage())
                .contains("blocked=data")
                .doesNotContain("iVBORw0KGgo");
    }

    @Test
    @DisplayName("Oversize body (> 16 KB) returns 413 Payload Too Large without parsing or logging")
    void oversizeBody_returns413() throws Exception {
        String huge = "{\"csp-report\":{\"document-uri\":\"" + "a".repeat(20 * 1024) + "\"}}";

        mockMvc.perform(post("/api/public/csp-report")
                        .contentType("application/csp-report")
                        .content(huge))
                .andExpect(status().isPayloadTooLarge());

        assertThat(appender.list).isEmpty();
    }

    @Test
    @DisplayName("Invalid JSON returns 204 No Content silently without logging")
    void invalidJson_returns204() throws Exception {
        mockMvc.perform(post("/api/public/csp-report")
                        .contentType("application/csp-report")
                        .content("{not-valid-json"))
                .andExpect(status().isNoContent());

        assertThat(appender.list).isEmpty();
    }

    @Test
    @DisplayName("Missing, null, and object field values return 204 and log placeholders instead of 500")
    void missingNullAndObjectFields_return204WithoutError() throws Exception {
        String missingFields = "{\"csp-report\":{}}";
        String nullFields = """
                {
                  "csp-report": {
                    "effective-directive": null,
                    "blocked-uri": null,
                    "document-uri": null,
                    "source-file": null,
                    "line-number": null,
                    "disposition": null
                  }
                }
                """;
        String objectFields = """
                {
                  "csp-report": {
                    "effective-directive": {"nested": "value"},
                    "blocked-uri": {"nested": "value"},
                    "document-uri": {"nested": "value"},
                    "source-file": {"nested": "value"},
                    "line-number": {"nested": 1},
                    "disposition": {"nested": "report"}
                  }
                }
                """;

        for (String payload : new String[]{missingFields, nullFields, objectFields}) {
            mockMvc.perform(post("/api/public/csp-report")
                            .contentType("application/csp-report")
                            .content(payload))
                    .andExpect(status().isNoContent());
        }

        assertThat(appender.list).hasSize(3);
        for (ILoggingEvent event : appender.list) {
            assertThat(event.getFormattedMessage())
                    .isEqualTo("CSP report: directive=- blocked=- document=- source=- line=- disposition=-");
        }
    }

    @Test
    @DisplayName("Out-of-range line-number values return 204 and log line=- while valid integers and decimals keep their integer value")
    void lineNumberBounds_outOfRangeLogsDashAndValidNumbersLogValue() throws Exception {
        String[] outOfRange = {"9223372036854775808", "99999999999999999999", "1e40", "-1e400"};
        for (String rawNumber : outOfRange) {
            String payload = "{\"csp-report\":{\"effective-directive\":\"script-src\",\"line-number\":" + rawNumber + "}}";
            mockMvc.perform(post("/api/public/csp-report")
                            .contentType("application/csp-report")
                            .content(payload))
                    .andExpect(status().isNoContent());
        }

        mockMvc.perform(post("/api/public/csp-report")
                        .contentType("application/csp-report")
                        .content("{\"csp-report\":{\"effective-directive\":\"script-src\",\"line-number\":12}}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/public/csp-report")
                        .contentType("application/csp-report")
                        .content("{\"csp-report\":{\"effective-directive\":\"script-src\",\"line-number\":1.7}}"))
                .andExpect(status().isNoContent());

        assertThat(appender.list).hasSize(6);
        assertThat(appender.list.get(0).getFormattedMessage()).contains("line=- ");
        assertThat(appender.list.get(1).getFormattedMessage()).contains("line=- ");
        assertThat(appender.list.get(2).getFormattedMessage()).contains("line=- ");
        assertThat(appender.list.get(3).getFormattedMessage()).contains("line=- ");
        assertThat(appender.list.get(4).getFormattedMessage()).contains("line=12 ");
        assertThat(appender.list.get(5).getFormattedMessage()).contains("line=1 ");
    }

    @Test
    @DisplayName("CR/LF and control characters are stripped and fields are capped at 200 chars")
    void crLfStripped_andFieldsCapped() throws Exception {
        String longDirective = "script-src-" + "x".repeat(250);
        String payload = """
                {
                  "csp-report": {
                    "document-uri": "https://www.athleticaos.com/page\\r\\nFAKE_LOG_LINE?secret=1#frag",
                    "effective-directive": "%s\\r\\nINJECTED",
                    "blocked-uri": "https://evil.example/path\\r\\nINJECTED",
                    "source-file": "https://www.athleticaos.com/app.js\\nINJECTED?tok=1",
                    "line-number": 7,
                    "disposition": "report\\r\\nFAKE"
                  }
                }
                """.formatted(longDirective);

        mockMvc.perform(post("/api/public/csp-report")
                        .contentType("application/csp-report")
                        .content(payload))
                .andExpect(status().isNoContent());

        assertThat(appender.list).hasSize(1);
        String msg = appender.list.get(0).getFormattedMessage();
        assertThat(msg)
                .doesNotContain("\r")
                .doesNotContain("\n")
                .doesNotContain("secret=1")
                .doesNotContain("tok=1")
                .contains("directive=" + longDirective.substring(0, 200) + " ")
                .contains("disposition=reportFAKE");
    }

    @Test
    @DisplayName("Rate limit drops reports after 60 within 10 minutes and allows again after window")
    void rateLimitDropsAfter60AndAllowsAfterWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T08:00:00Z"));
        CspReportRateLimiter realLimiter = new CspReportRateLimiter(clock);
        PublicCspReportController controller = new PublicCspReportController(realLimiter, objectMapper);

        byte[] payload = """
                {"csp-report":{"document-uri":"https://www.athleticaos.com/","effective-directive":"script-src","blocked-uri":"inline","disposition":"report"}}
                """.getBytes(StandardCharsets.UTF_8);

        for (int i = 0; i < 60; i++) {
            ResponseEntity<Void> res = controller.receiveReport(mockRequest("198.51.100.5", payload));
            assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        }
        assertThat(appender.list).hasSize(60);

        // 61st within window -> 204 and dropped silently (no log line)
        ResponseEntity<Void> dropped = controller.receiveReport(mockRequest("198.51.100.5", payload));
        assertThat(dropped.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(appender.list).hasSize(60);

        // Advance past 10-minute window -> allowed again
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        ResponseEntity<Void> allowedAgain = controller.receiveReport(mockRequest("198.51.100.5", payload));
        assertThat(allowedAgain.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(appender.list).hasSize(61);
    }

    private static MockHttpServletRequest mockRequest(String remoteAddr, byte[] body) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/public/csp-report");
        req.setRemoteAddr(remoteAddr);
        req.setContentType("application/csp-report");
        req.setContent(body);
        return req;
    }

    private static class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zoneId = ZoneId.of("UTC");

        MutableClock(Instant initial) {
            this.instant = initial;
        }

        void advance(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zoneId;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
