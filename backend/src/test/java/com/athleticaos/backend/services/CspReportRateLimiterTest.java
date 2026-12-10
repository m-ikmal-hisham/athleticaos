package com.athleticaos.backend.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class CspReportRateLimiterTest {

    private MutableClock clock;
    private CspReportRateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-10T08:00:00Z"));
        rateLimiter = new CspReportRateLimiter(clock);
    }

    @Test
    @DisplayName("Allows up to 60 reports within 10 rolling minutes, drops 61st")
    void allowsMax60ReportsPer10Minutes() {
        String ip = "192.168.1.10";

        for (int i = 1; i <= 60; i++) {
            assertThat(rateLimiter.tryAcquire(ip))
                    .as("Report %d should be allowed", i)
                    .isTrue();
        }

        assertThat(rateLimiter.tryAcquire(ip))
                .as("61st report within 10 minutes should be dropped")
                .isFalse();
        assertThat(rateLimiter.isRateLimited(ip)).isTrue();
    }

    @Test
    @DisplayName("Allows reports again after 10-minute rolling window elapses")
    void allowsAgainAfterWindow() {
        String ip = "192.168.1.20";

        for (int i = 0; i < 60; i++) {
            assertThat(rateLimiter.tryAcquire(ip)).isTrue();
        }
        assertThat(rateLimiter.tryAcquire(ip)).isFalse();

        // Still within 10-minute window
        clock.advance(Duration.ofMinutes(9).plusSeconds(59));
        assertThat(rateLimiter.tryAcquire(ip)).isFalse();

        // Advance past 10-minute window
        clock.advance(Duration.ofSeconds(2));
        assertThat(rateLimiter.isRateLimited(ip)).isFalse();
        assertThat(rateLimiter.tryAcquire(ip))
                .as("Should be allowed after 10-minute window expired")
                .isTrue();
    }

    @Test
    @DisplayName("Different IP addresses are rate-limited independently")
    void differentIpsAreIndependent() {
        String ipA = "10.0.0.1";
        String ipB = "10.0.0.2";

        for (int i = 0; i < 60; i++) {
            assertThat(rateLimiter.tryAcquire(ipA)).isTrue();
        }
        assertThat(rateLimiter.tryAcquire(ipA)).isFalse();
        assertThat(rateLimiter.tryAcquire(ipB)).isTrue();
    }

    @Test
    @DisplayName("Null or blank IP does not block and does not fail")
    void nullOrBlankIpHandledGracefully() {
        assertThat(rateLimiter.tryAcquire(null)).isTrue();
        assertThat(rateLimiter.tryAcquire("")).isTrue();
        assertThat(rateLimiter.tryAcquire("   ")).isTrue();
        assertThat(rateLimiter.isRateLimited(null)).isFalse();
    }

    @Test
    @DisplayName("evictExpired removes expired keys and keeps active ones")
    void evictExpiredRemovesExpiredKeys() {
        assertThat(rateLimiter.tryAcquire("10.0.0.1")).isTrue();
        clock.advance(Duration.ofMinutes(6));
        assertThat(rateLimiter.tryAcquire("10.0.0.2")).isTrue();

        clock.advance(Duration.ofMinutes(5)); // .1 is 11m old (expired); .2 is 5m old (active)
        rateLimiter.evictExpired();

        assertThat(rateLimiter.cacheSize()).isEqualTo(1);
    }

    @Test
    @DisplayName("Cap evicts expired entries first, then oldest active entry")
    void capIsRespected() {
        CspReportRateLimiter capped = new CspReportRateLimiter(clock, 3);

        capped.tryAcquire("10.0.0.1");
        clock.advance(Duration.ofMinutes(6));
        capped.tryAcquire("10.0.0.2");
        clock.advance(Duration.ofMinutes(1));
        capped.tryAcquire("10.0.0.3");
        clock.advance(Duration.ofMinutes(4)); // .1 is 11m old (expired)

        capped.tryAcquire("10.0.0.4");
        assertThat(capped.cacheSize()).isEqualTo(3);

        // All 3 (.2, .3, .4) are active -> adding .5 evicts oldest (.2)
        clock.advance(Duration.ofSeconds(10));
        capped.tryAcquire("10.0.0.5");
        assertThat(capped.cacheSize()).isEqualTo(3);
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
