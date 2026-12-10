package com.athleticaos.backend.services.analytics;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class VisitorKeyServiceTest {

    @Test
    @DisplayName("Same IP + UA yields identical 64-char hex key within the same Malaysia day, and rotates at midnight MYT")
    void keyIsStableWithinMalaysiaDay_andRotatesAtMidnightMyt() {
        // 2026-12-10 23:55:00+08:00 == 2026-12-10 15:55:00Z
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T15:55:00Z"));
        VisitorKeyService service = new VisitorKeyService(clock, new SecureRandom());

        assertThat(service.currentSaltDate()).isEqualTo(LocalDate.of(2026, 12, 10));

        String key1 = service.computeDailyKey("203.0.113.10", "Mozilla/5.0 Chrome/131");
        String key2 = service.computeDailyKey("203.0.113.10", "Mozilla/5.0 Chrome/131");
        String otherIpKey = service.computeDailyKey("203.0.113.11", "Mozilla/5.0 Chrome/131");
        String otherUaKey = service.computeDailyKey("203.0.113.10", "Mozilla/5.0 Safari/18");

        assertThat(key1)
                .hasSize(64)
                .matches("^[0-9a-f]{64}$")
                .isEqualTo(key2)
                .isNotEqualTo(otherIpKey)
                .isNotEqualTo(otherUaKey);

        // Advance 4 minutes -> still 23:59 MYT (same day)
        clock.advance(Duration.ofMinutes(4));
        assertThat(service.computeDailyKey("203.0.113.10", "Mozilla/5.0 Chrome/131")).isEqualTo(key1);

        // Advance 2 minutes -> 2026-12-11 00:01 MYT (new reporting day)
        clock.advance(Duration.ofMinutes(2));
        String nextDayKey = service.computeDailyKey("203.0.113.10", "Mozilla/5.0 Chrome/131");

        assertThat(service.currentSaltDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(nextDayKey)
                .hasSize(64)
                .matches("^[0-9a-f]{64}$")
                .isNotEqualTo(key1);
    }

    @Test
    @DisplayName("Scheduled midnight MYT rotation refreshes salt cleanly")
    void scheduledRotationRefreshesSalt() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T15:59:59Z"));
        VisitorKeyService service = new VisitorKeyService(clock, new SecureRandom());
        String day1Key = service.computeDailyKey("198.51.100.1", "Mozilla/5.0");

        clock.advance(Duration.ofSeconds(1)); // 2026-12-11 00:00:00+08:00
        service.rotateSaltForToday();

        assertThat(service.currentSaltDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(service.computeDailyKey("198.51.100.1", "Mozilla/5.0")).isNotEqualTo(day1Key);
    }

    @Test
    @DisplayName("Fresh service instance (restart) uses a new random salt")
    void freshInstanceGeneratesDifferentSalt() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-10T04:00:00Z"), ZoneId.of("UTC"));
        VisitorKeyService first = new VisitorKeyService(fixedClock, new SecureRandom());
        VisitorKeyService second = new VisitorKeyService(fixedClock, new SecureRandom());

        String keyA = first.computeDailyKey("203.0.113.1", "Mozilla/5.0");
        String keyB = second.computeDailyKey("203.0.113.1", "Mozilla/5.0");

        assertThat(keyA).isNotEqualTo(keyB);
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
