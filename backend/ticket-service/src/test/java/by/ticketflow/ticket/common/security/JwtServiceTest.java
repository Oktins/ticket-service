package by.ticketflow.ticket.common.security;

import by.ticketflow.ticket.common.config.SecurityProperties;
import by.ticketflow.ticket.common.domain.UserRole;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    @Test
    void issue_thenParse_returnsClaims() {
        MutableClock clock = new MutableClock(Instant.parse("2026-03-06T12:00:00Z"));
        JwtService service = service(clock, "test-jwt-secret-must-be-at-least-32-bytes-long");

        String token = service.issue(new CurrentUser(7L, "agent@ticketflow.by", UserRole.AGENT));
        CurrentUser parsed = service.parse(token).orElseThrow();

        assertThat(parsed.id()).isEqualTo(7L);
        assertThat(parsed.email()).isEqualTo("agent@ticketflow.by");
        assertThat(parsed.role()).isEqualTo(UserRole.AGENT);
        assertThat(service.expiresInSeconds()).isEqualTo(900);
    }

    @Test
    void parse_expiredToken_isEmpty() {
        MutableClock clock = new MutableClock(Instant.parse("2026-03-06T12:00:00Z"));
        JwtService service = service(clock, "test-jwt-secret-must-be-at-least-32-bytes-long");
        String token = service.issue(new CurrentUser(1L, "a@b.c", UserRole.CLIENT));
        clock.plus(Duration.ofMinutes(16));

        assertThat(service.parse(token)).isEmpty();
    }

    @Test
    void parse_tamperedToken_isEmpty() {
        MutableClock clock = new MutableClock(Instant.parse("2026-03-06T12:00:00Z"));
        JwtService service = service(clock, "test-jwt-secret-must-be-at-least-32-bytes-long");
        String token = service.issue(new CurrentUser(1L, "a@b.c", UserRole.CLIENT));

        assertThat(service.parse(token + "x")).isEmpty();
    }

    @Test
    void constructor_shortSecret_failsFast() {
        assertThatThrownBy(() -> service(Clock.systemUTC(), "too-short"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32");
    }

    private static JwtService service(Clock clock, String secret) {
        return new JwtService(new SecurityProperties(secret, Duration.ofMinutes(15), Duration.ofDays(7), false, 5, Duration.ofMinutes(15)), clock);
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
