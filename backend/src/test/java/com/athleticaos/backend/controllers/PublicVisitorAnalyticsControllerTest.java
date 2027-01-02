package com.athleticaos.backend.controllers;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.athleticaos.backend.config.VisitorAnalyticsProperties;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.analytics.VisitorAnalyticsBuffer;
import com.athleticaos.backend.services.analytics.VisitorAnalyticsRateLimiter;
import com.athleticaos.backend.services.analytics.VisitorBotFilter;
import com.athleticaos.backend.services.analytics.VisitorKeyService;
import com.athleticaos.backend.services.analytics.VisitorPageViewEvent;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PublicVisitorAnalyticsController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, VisitorAnalyticsProperties.class, VisitorBotFilter.class})
class PublicVisitorAnalyticsControllerTest {

    private static final String BROWSER_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VisitorAnalyticsProperties properties;

    @MockitoBean
    private VisitorAnalyticsRateLimiter rateLimiter;

    @MockitoBean
    private VisitorKeyService visitorKeyService;

    @MockitoBean
    private VisitorAnalyticsBuffer buffer;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private Logger rootPackageLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() throws Exception {
        doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());

        properties.setEnabled(true);
        when(rateLimiter.tryAcquire(anyString())).thenReturn(true);
        when(visitorKeyService.computeDailyKey(anyString(), anyString())).thenReturn("a".repeat(64));
        when(buffer.offer(any())).thenReturn(true);

        rootPackageLogger = (Logger) LoggerFactory.getLogger("com.athleticaos.backend");
        appender = new ListAppender<>();
        appender.start();
        rootPackageLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        rootPackageLogger.detachAppender(appender);
    }

    @Test
    @DisplayName("Valid beacon (text/plain JSON) returns 204, enqueues event with country and external referrer, and logs nothing sensitive")
    void validBeacon_enqueuesEventAndReturns204() throws Exception {
        String payload = """
                {
                  "pageType": "tournament_detail",
                  "entityType": "tournament",
                  "entityRef": "msia-7s-2026",
                  "routeTemplate": "/tournaments/:id",
                  "lang": "ms",
                  "device": "phone",
                  "referrerHost": "WWW.GOOGLE.COM"
                }
                """;

        mockMvc.perform(post("/api/public/analytics/pv")
                        .with(r -> { r.setRemoteAddr("203.0.113.42"); return r; })
                        .header(HttpHeaders.USER_AGENT, BROWSER_UA)
                        .header("CloudFront-Viewer-Country", "MY")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content(payload))
                .andExpect(status().isNoContent());

        ArgumentCaptor<VisitorPageViewEvent> captor = ArgumentCaptor.forClass(VisitorPageViewEvent.class);
        verify(buffer).offer(captor.capture());

        VisitorPageViewEvent event = captor.getValue();
        assertThat(event.pageType()).isEqualTo("tournament_detail");
        assertThat(event.entityType()).isEqualTo("tournament");
        assertThat(event.entityRef()).isEqualTo("msia-7s-2026");
        assertThat(event.routeTemplate()).isEqualTo("/tournaments/:id");
        assertThat(event.lang()).isEqualTo("ms");
        assertThat(event.device()).isEqualTo("phone");
        assertThat(event.referrerHost()).isEqualTo("www.google.com");
        assertThat(event.country()).isEqualTo("MY");
        assertThat(event.visitorDayKey()).isEqualTo("a".repeat(64));

        for (ILoggingEvent logEvent : appender.list) {
            String msg = logEvent.getFormattedMessage();
            assertThat(msg)
                    .doesNotContain("203.0.113.42")
                    .doesNotContain(BROWSER_UA)
                    .doesNotContain("a".repeat(64))
                    .doesNotContain("msia-7s-2026");
        }
    }

    @Test
    @DisplayName("Own-domain referrerHost is dropped to null and invalid CloudFront country becomes null")
    void ownDomainReferrerAndInvalidCountry_normalisedToNull() throws Exception {
        String payload = """
                {
                  "pageType": "home",
                  "routeTemplate": "/",
                  "lang": "en",
                  "device": "desktop",
                  "referrerHost": "www.athleticaos.com"
                }
                """;

        mockMvc.perform(post("/api/public/analytics/pv")
                        .header(HttpHeaders.USER_AGENT, BROWSER_UA)
                        .header("CloudFront-Viewer-Country", "my")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isNoContent());

        ArgumentCaptor<VisitorPageViewEvent> captor = ArgumentCaptor.forClass(VisitorPageViewEvent.class);
        verify(buffer).offer(captor.capture());
        assertThat(captor.getValue().referrerHost()).isNull();
        assertThat(captor.getValue().country()).isNull();
    }

    @Test
    @DisplayName("Body larger than 2 KB returns 413 Payload Too Large without enqueueing")
    void oversizeBody_returns413() throws Exception {
        String huge = "{\"pageType\":\"home\",\"routeTemplate\":\"/" + "a".repeat(2100) + "\"}";

        mockMvc.perform(post("/api/public/analytics/pv")
                        .header(HttpHeaders.USER_AGENT, BROWSER_UA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(huge))
                .andExpect(status().isPayloadTooLarge());

        verify(buffer, never()).offer(any());
    }

    @Test
    @DisplayName("Disabled flag ignores request and returns 204")
    void disabledFlag_ignoresAndReturns204() throws Exception {
        properties.setEnabled(false);

        mockMvc.perform(post("/api/public/analytics/pv")
                        .header(HttpHeaders.USER_AGENT, BROWSER_UA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageType\":\"home\",\"routeTemplate\":\"/\",\"lang\":\"en\",\"device\":\"desktop\"}"))
                .andExpect(status().isNoContent());

        verify(buffer, never()).offer(any());
    }

    @Test
    @DisplayName("Sec-GPC: 1 and DNT: 1 are ignored with 204")
    void privacyHeaders_ignoredWith204() throws Exception {
        String valid = "{\"pageType\":\"home\",\"routeTemplate\":\"/\",\"lang\":\"en\",\"device\":\"desktop\"}";

        mockMvc.perform(post("/api/public/analytics/pv")
                        .header(HttpHeaders.USER_AGENT, BROWSER_UA)
                        .header("Sec-GPC", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valid))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/public/analytics/pv")
                        .header(HttpHeaders.USER_AGENT, BROWSER_UA)
                        .header("DNT", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valid))
                .andExpect(status().isNoContent());

        verify(buffer, never()).offer(any());
    }

    @Test
    @DisplayName("Bots and missing User-Agent are ignored with 204")
    void botsAndMissingUa_ignoredWith204() throws Exception {
        String valid = "{\"pageType\":\"home\",\"routeTemplate\":\"/\",\"lang\":\"en\",\"device\":\"desktop\"}";

        mockMvc.perform(post("/api/public/analytics/pv")
                        .header(HttpHeaders.USER_AGENT, "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valid))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/public/analytics/pv")
                        .header(HttpHeaders.USER_AGENT, "curl/8.6.0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valid))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/public/analytics/pv")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valid))
                .andExpect(status().isNoContent());

        verify(buffer, never()).offer(any());
    }

    @Test
    @DisplayName("Invalid fields (pageType, entityType/Ref, routeTemplate with query, lang, device, referrerHost URL) return 204 without enqueueing")
    void invalidFields_silentlyIgnoredWith204() throws Exception {
        String[] invalidPayloads = {
                "{not-json",
                "[]",
                "{\"pageType\":\"unknown\",\"routeTemplate\":\"/\",\"lang\":\"en\",\"device\":\"desktop\"}",
                "{\"pageType\":\"tournament_detail\",\"entityType\":\"user\",\"entityRef\":\"123\",\"routeTemplate\":\"/tournaments/:id\",\"lang\":\"en\",\"device\":\"desktop\"}",
                "{\"pageType\":\"tournament_detail\",\"entityType\":\"tournament\",\"routeTemplate\":\"/tournaments/:id\",\"lang\":\"en\",\"device\":\"desktop\"}",
                "{\"pageType\":\"home\",\"entityRef\":\"stray\",\"routeTemplate\":\"/\",\"lang\":\"en\",\"device\":\"desktop\"}",
                "{\"pageType\":\"home\",\"routeTemplate\":\"no-leading-slash\",\"lang\":\"en\",\"device\":\"desktop\"}",
                "{\"pageType\":\"home\",\"routeTemplate\":\"/tournaments?tab=live\",\"lang\":\"en\",\"device\":\"desktop\"}",
                "{\"pageType\":\"home\",\"routeTemplate\":\"/\",\"lang\":\"fr\",\"device\":\"desktop\"}",
                "{\"pageType\":\"home\",\"routeTemplate\":\"/\",\"lang\":\"en\",\"device\":\"tv\"}",
                "{\"pageType\":\"home\",\"routeTemplate\":\"/\",\"lang\":\"en\",\"device\":\"desktop\",\"referrerHost\":\"https://google.com/search?q=rugby\"}",
                "{}",
                "{\"pageType\":null,\"routeTemplate\":null,\"lang\":null,\"device\":null,\"referrerHost\":null}",
                "{\"pageType\":{\"nested\":1},\"routeTemplate\":{\"nested\":1},\"lang\":{\"nested\":1},\"device\":{\"nested\":1},\"referrerHost\":{\"nested\":1}}"
        };

        for (String payload : invalidPayloads) {
            mockMvc.perform(post("/api/public/analytics/pv")
                            .header(HttpHeaders.USER_AGENT, BROWSER_UA)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isNoContent());
        }

        verify(buffer, never()).offer(any());
    }

    @Test
    @DisplayName("Rate limit allows 120 events per 10 minutes, drops 121st with 204, and recovers after window")
    void rateLimit_enforces120Per10Minutes() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T08:00:00Z"));
        VisitorAnalyticsProperties props = new VisitorAnalyticsProperties();
        VisitorAnalyticsRateLimiter realLimiter = new VisitorAnalyticsRateLimiter(clock);
        VisitorBotFilter realBotFilter = new VisitorBotFilter();
        VisitorKeyService realKeyService = new VisitorKeyService(clock, new SecureRandom());
        VisitorAnalyticsBuffer realBuffer = new VisitorAnalyticsBuffer(1000, clock);

        PublicVisitorAnalyticsController controller = new PublicVisitorAnalyticsController(
                props, realLimiter, realBotFilter, realKeyService, realBuffer, objectMapper, clock
        );

        byte[] payload = "{\"pageType\":\"home\",\"routeTemplate\":\"/\",\"lang\":\"en\",\"device\":\"desktop\"}"
                .getBytes(StandardCharsets.UTF_8);

        for (int i = 0; i < 120; i++) {
            ResponseEntity<Void> res = controller.recordPageView(mockRequest("198.51.100.9", payload));
            assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        }
        assertThat(realBuffer.size()).isEqualTo(120);

        // 121st within 10-minute window -> 204 and dropped silently
        ResponseEntity<Void> dropped = controller.recordPageView(mockRequest("198.51.100.9", payload));
        assertThat(dropped.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(realBuffer.size()).isEqualTo(120);

        // Advance past 10-minute window -> accepted again
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        ResponseEntity<Void> recovered = controller.recordPageView(mockRequest("198.51.100.9", payload));
        assertThat(recovered.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(realBuffer.size()).isEqualTo(121);
    }

    private static MockHttpServletRequest mockRequest(String remoteAddr, byte[] body) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/public/analytics/pv");
        req.setRemoteAddr(remoteAddr);
        req.addHeader(HttpHeaders.USER_AGENT, BROWSER_UA);
        req.setContentType(MediaType.TEXT_PLAIN_VALUE);
        req.setContent(body);
        return req;
    }

    private static class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone = ZoneId.of("UTC");

        MutableClock(Instant initial) {
            this.instant = initial;
        }

        void advance(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
