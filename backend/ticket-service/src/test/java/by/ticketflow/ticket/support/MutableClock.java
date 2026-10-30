package by.ticketflow.ticket.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

public final class MutableClock extends Clock {

    public static final Instant START = Instant.parse("2026-03-06T12:00:00Z");
    public static final MutableClock INSTANCE = new MutableClock();

    private final AtomicReference<Instant> current = new AtomicReference<>(START);
    private final ZoneId zone = ZoneId.of("Europe/Minsk");

    public void reset() {
        current.set(START);
    }

    public void set(Instant instant) {
        current.set(instant);
    }

    public void plus(Duration duration) {
        current.updateAndGet(instant -> instant.plus(duration));
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.fixed(instant(), zone);
    }

    @Override
    public Instant instant() {
        return current.get();
    }
}
