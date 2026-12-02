package com.athleticaos.backend.services;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoginAttemptServiceTest {

    private static final String IP = "1.2.3.4";
    private static final String OTHER_IP = "203.0.113.9";

    private final LoginAttemptService service = new LoginAttemptService();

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
}
