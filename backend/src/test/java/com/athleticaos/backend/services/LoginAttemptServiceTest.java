package com.athleticaos.backend.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class LoginAttemptServiceTest {

    private static final String IP = "1.2.3.4";
    private static final String OTHER_IP = "203.0.113.9";
    private static final String EMAIL = "player@example.com";
    private static final String OTHER_EMAIL = "coach@example.com";

    private MutableClock clock;
    private LoginAttemptService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-10-18T12:00:00Z"));
        service = new LoginAttemptService(clock);
    }

    @Test
    void fiveFailuresLockThatIpOnlyForFifteenMinutes() {
        for (int i = 0; i < 5; i++) {
            service.recordFailure(IP);
        }

        assertThat(service.isBlocked(IP)).isTrue();
        assertThat(service.getRemainingLockoutMinutes(IP)).isEqualTo(15);
        assertThat(service.isBlocked(OTHER_IP)).isFalse();
        assertThat(service.getRemainingLockoutMinutes(OTHER_IP)).isZero();
    }

    @Test
    void fourFailuresDoNotLock() {
        for (int i = 0; i < 4; i++) {
            service.recordFailure(IP);
        }

        assertThat(service.isBlocked(IP)).isFalse();
    }

    @Test
    void successResetsFailureCounter() {
        for (int i = 0; i < 4; i++) {
            service.recordFailure(IP);
        }
        service.recordSuccess(IP);
        service.recordFailure(IP);

        assertThat(service.isBlocked(IP)).isFalse();
    }

    @Test
    void tenEmailFailuresBlockThatEmailForFifteenMinutes() {
        for (int i = 0; i < 10; i++) {
            service.recordEmailFailure(EMAIL);
        }

        assertThat(service.isEmailBlocked(EMAIL)).isTrue();
        assertThat(service.getEmailRemainingLockoutMinutes(EMAIL)).isEqualTo(15);
        assertThat(service.isEmailBlocked(OTHER_EMAIL)).isFalse();
        assertThat(service.getEmailRemainingLockoutMinutes(OTHER_EMAIL)).isZero();
    }

    @Test
    void nineEmailFailuresDoNotBlock() {
        for (int i = 0; i < 9; i++) {
            service.recordEmailFailure(EMAIL);
        }

        assertThat(service.isEmailBlocked(EMAIL)).isFalse();
        assertThat(service.getEmailRemainingLockoutMinutes(EMAIL)).isZero();
    }

    @Test
    void emailNormalisationTreatsCaseAndWhitespaceAsSameAccount() {
        for (int i = 0; i < 3; i++) {
            service.recordEmailFailure("  Player@Example.COM  ");
        }
        for (int i = 0; i < 4; i++) {
            service.recordEmailFailure("PLAYER@EXAMPLE.COM");
        }
        for (int i = 0; i < 3; i++) {
            service.recordEmailFailure("\tplayer@example.com\n");
        }

        assertThat(service.isEmailBlocked(EMAIL)).isTrue();
        assertThat(service.isEmailBlocked("  PLAYER@example.com ")).isTrue();
        assertThat(service.emailCacheSize()).isEqualTo(1);
    }

    @Test
    void blankOrNullEmailDoesNotTouchEmailCounter() {
        for (int i = 0; i < 12; i++) {
            service.recordEmailFailure(null);
            service.recordEmailFailure("");
            service.recordEmailFailure("   ");
        }

        assertThat(service.isEmailBlocked(null)).isFalse();
        assertThat(service.isEmailBlocked("   ")).isFalse();
        assertThat(service.emailCacheSize()).isZero();
    }

    @Test
    void emailLockoutAndRollingWindowExpireWithMovedClock() {
        // 5 failures at T=0, then 16 minutes later 5 more -> old 5 rolled off, not blocked
        for (int i = 0; i < 5; i++) {
            service.recordEmailFailure(EMAIL);
        }
        clock.advance(Duration.ofMinutes(16));
        for (int i = 0; i < 5; i++) {
            service.recordEmailFailure(EMAIL);
        }
        assertThat(service.isEmailBlocked(EMAIL)).isFalse();

        // 5 more within the same window -> now 10 in window -> blocked for 15 minutes
        for (int i = 0; i < 5; i++) {
            service.recordEmailFailure(EMAIL);
        }
        assertThat(service.isEmailBlocked(EMAIL)).isTrue();
        assertThat(service.getEmailRemainingLockoutMinutes(EMAIL)).isEqualTo(15);

        clock.advance(Duration.ofMinutes(14));
        assertThat(service.isEmailBlocked(EMAIL)).isTrue();
        assertThat(service.getEmailRemainingLockoutMinutes(EMAIL)).isEqualTo(1);

        clock.advance(Duration.ofMinutes(1));
        assertThat(service.isEmailBlocked(EMAIL)).isFalse();
        assertThat(service.getEmailRemainingLockoutMinutes(EMAIL)).isZero();
    }

    @Test
    void emailSuccessClearsFailureCounter() {
        for (int i = 0; i < 9; i++) {
            service.recordEmailFailure(EMAIL);
        }
        service.recordEmailSuccess("  PLAYER@EXAMPLE.COM ");
        service.recordEmailFailure(EMAIL);

        assertThat(service.isEmailBlocked(EMAIL)).isFalse();
    }

    @Test
    void evictExpiredRemovesExpiredEntriesAndKeepsActiveOnes() {
        service.recordFailure("10.0.0.1");
        service.recordEmailFailure("old@example.com");

        clock.advance(Duration.ofMinutes(10));
        service.recordFailure("10.0.0.2");
        service.recordEmailFailure("fresh@example.com");

        clock.advance(Duration.ofMinutes(6)); // T+16m: old expired, fresh still at T+6m
        service.evictExpired();

        assertThat(service.ipCacheSize()).isEqualTo(1);
        assertThat(service.emailCacheSize()).isEqualTo(1);
    }

    @Test
    void capEvictsExpiredFirstThenOldestActiveEntry() {
        LoginAttemptService capped = new LoginAttemptService(clock, 3);

        // Fill IP map with 3 entries; first one expires while the other two stay active
        capped.recordFailure("10.0.0.1");
        clock.advance(Duration.ofMinutes(10));
        capped.recordFailure("10.0.0.2");
        clock.advance(Duration.ofMinutes(1));
        capped.recordFailure("10.0.0.3");
        clock.advance(Duration.ofMinutes(5)); // 10.0.0.1 is now 16m old (expired); .2 is 6m; .3 is 5m

        capped.recordFailure("10.0.0.4");
        assertThat(capped.ipCacheSize()).isEqualTo(3);

        // Now all 3 (.2, .3, .4) are active; adding .5 evicts oldest (.2) so size stays at 3
        clock.advance(Duration.ofSeconds(10));
        for (int i = 0; i < 4; i++) {
            capped.recordFailure("10.0.0.3"); // keep .3 newer than .2
        }
        capped.recordFailure("10.0.0.5");
        assertThat(capped.ipCacheSize()).isEqualTo(3);
        assertThat(capped.isBlocked("10.0.0.3")).isTrue();

        // Verify email map cap as well
        capped.recordEmailFailure("a@example.com");
        clock.advance(Duration.ofSeconds(1));
        capped.recordEmailFailure("b@example.com");
        clock.advance(Duration.ofSeconds(1));
        capped.recordEmailFailure("c@example.com");
        clock.advance(Duration.ofSeconds(1));
        capped.recordEmailFailure("d@example.com");
        assertThat(capped.emailCacheSize()).isEqualTo(3);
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
