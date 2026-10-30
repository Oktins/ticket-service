package by.ticketflow.ticket.common.security;

import by.ticketflow.ticket.common.config.SecurityProperties;
import by.ticketflow.ticket.common.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptLimiterTest {

    @Test
    void checkAllowed_afterWindow_forgetsFailures() {
        MutableClock clock = new MutableClock(Instant.parse("2026-03-02T07:00:00Z"));
        LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock, properties());
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("lost@ticketflow.test");
        }
        assertThatThrownBy(() -> limiter.checkAllowed("lost@ticketflow.test"))
                .isInstanceOf(TooManyRequestsException.class);

        clock.plus(Duration.ofMinutes(16));

        assertThatCode(() -> limiter.checkAllowed("lost@ticketflow.test")).doesNotThrowAnyException();
    }

    private static SecurityProperties properties() {
        return new SecurityProperties("secret-secret-secret-secret-secret", Duration.ofMinutes(15), Duration.ofDays(7), false, 5, Duration.ofMinutes(15));
    }

    private static final class MutableClock extends Clock {
        private Instant now;
        private MutableClock(Instant now) { this.now = now; }
        private void plus(Duration duration) { now = now.plus(duration); }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
