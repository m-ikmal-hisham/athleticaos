package com.athleticaos.backend.services.analytics;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ParameterizedPreparedStatementSetter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class VisitorAnalyticsBufferTest {

    private Logger bufferLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        bufferLogger = (Logger) LoggerFactory.getLogger(VisitorAnalyticsBuffer.class);
        appender = new ListAppender<>();
        appender.start();
        bufferLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        bufferLogger.detachAppender(appender);
    }

    @Test
    @DisplayName("Full buffer drops events, tracks count, and logs WARN at most once per minute")
    void fullBuffer_dropsAndRateLimitsWarn() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T08:00:00Z"));
        VisitorAnalyticsBuffer buffer = new VisitorAnalyticsBuffer(2, clock);

        assertThat(buffer.offer(sampleEvent("k1"))).isTrue();
        assertThat(buffer.offer(sampleEvent("k2"))).isTrue();
        assertThat(buffer.offer(sampleEvent("k3"))).isFalse();
        assertThat(buffer.offer(sampleEvent("k4"))).isFalse();

        assertThat(buffer.size()).isEqualTo(2);
        assertThat(buffer.totalDropped()).isEqualTo(2);
        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.WARN);
        assertThat(appender.list.get(0).getFormattedMessage())
                .doesNotContain("k3")
                .doesNotContain("k4");

        // Still within 60s -> no second WARN
        clock.advance(Duration.ofSeconds(30));
        assertThat(buffer.offer(sampleEvent("k5"))).isFalse();
        assertThat(buffer.totalDropped()).isEqualTo(3);
        assertThat(appender.list).hasSize(1);

        // Past 60s -> emits second WARN
        clock.advance(Duration.ofSeconds(31));
        assertThat(buffer.offer(sampleEvent("k6"))).isFalse();
        assertThat(buffer.totalDropped()).isEqualTo(4);
        assertThat(appender.list).hasSize(2);
    }

    @Test
    @DisplayName("Flusher drains buffered events in JDBC batches and performs final drain on stop")
    @SuppressWarnings("unchecked")
    void flusher_drainsInBatchesAndOnShutdown() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-10T08:00:00Z"), ZoneId.of("UTC"));
        VisitorAnalyticsBuffer buffer = new VisitorAnalyticsBuffer(10, clock);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        VisitorAnalyticsFlusher flusher = new VisitorAnalyticsFlusher(buffer, jdbcTemplate, 5_000L, 2);

        buffer.offer(sampleEvent("k1"));
        buffer.offer(sampleEvent("k2"));
        buffer.offer(sampleEvent("k3"));

        int flushed = flusher.flushPending();
        assertThat(flushed).isEqualTo(3);
        assertThat(buffer.size()).isZero();
        verify(jdbcTemplate, times(2)).batchUpdate(
                anyString(),
                any(Collection.class),
                anyInt(),
                any(ParameterizedPreparedStatementSetter.class)
        );

        // Enqueue one more and trigger @PreDestroy stop() -> final drain executes
        buffer.offer(sampleEvent("k4"));
        flusher.stop();
        assertThat(buffer.size()).isZero();
        verify(jdbcTemplate, times(3)).batchUpdate(
                anyString(),
                any(Collection.class),
                anyInt(),
                any(ParameterizedPreparedStatementSetter.class)
        );
    }

    @Test
    @DisplayName("Failed flush logs only exception class name and batchSize, never row values, visitor key, or stack trace")
    @SuppressWarnings("unchecked")
    void failedFlush_doesNotLogRowValuesOrVisitorKey() {
        Logger flusherLogger = (Logger) LoggerFactory.getLogger(VisitorAnalyticsFlusher.class);
        ListAppender<ILoggingEvent> flusherAppender = new ListAppender<>();
        flusherAppender.start();
        flusherLogger.addAppender(flusherAppender);

        try {
            String secretKey = "deadbeef".repeat(8);
            String entityRef = "secret-tournament-slug-2026";
            Clock clock = Clock.fixed(Instant.parse("2026-12-10T08:00:00Z"), ZoneId.of("UTC"));
            VisitorAnalyticsBuffer buffer = new VisitorAnalyticsBuffer(10, clock);
            JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
            doThrow(new DataIntegrityViolationException(
                    "ERROR: value too long; Failing row contains (1, tournament_detail, tournament, "
                            + entityRef + ", " + secretKey + ")"))
                    .when(jdbcTemplate).batchUpdate(
                            anyString(),
                            any(Collection.class),
                            anyInt(),
                            any(ParameterizedPreparedStatementSetter.class)
                    );

            VisitorAnalyticsFlusher flusher = new VisitorAnalyticsFlusher(buffer, jdbcTemplate, 5_000L, 10);
            VisitorPageViewEvent ev = new VisitorPageViewEvent(
                    Instant.parse("2026-12-10T08:00:00Z"),
                    "tournament_detail",
                    "tournament",
                    entityRef,
                    "/tournaments/:id",
                    "en",
                    "phone",
                    null,
                    "MY",
                    secretKey
            );

            // Scheduled flush failure
            buffer.offer(ev);
            flusher.flushPendingSafely();

            // Shutdown drain failure
            buffer.offer(ev);
            flusher.stop();

            assertThat(flusherAppender.list).hasSize(2);
            for (ILoggingEvent logEvent : flusherAppender.list) {
                assertThat(logEvent.getLevel()).isEqualTo(Level.WARN);
                assertThat(logEvent.getThrowableProxy()).isNull();
                String msg = logEvent.getFormattedMessage();
                assertThat(msg)
                        .contains("DataIntegrityViolationException")
                        .contains("batchSize=1")
                        .doesNotContain(secretKey)
                        .doesNotContain(entityRef);
            }
        } finally {
            flusherLogger.detachAppender(flusherAppender);
        }
    }

    private static VisitorPageViewEvent sampleEvent(String key) {
        return new VisitorPageViewEvent(
                Instant.parse("2026-12-10T08:00:00Z"),
                "home",
                null,
                null,
                "/",
                "en",
                "desktop",
                null,
                "MY",
                key
        );
    }

    private static class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant initial) {
            this.instant = initial;
        }

        void advance(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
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
