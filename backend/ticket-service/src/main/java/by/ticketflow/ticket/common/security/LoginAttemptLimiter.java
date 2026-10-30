package by.ticketflow.ticket.common.security;

import by.ticketflow.ticket.common.config.SecurityProperties;
import by.ticketflow.ticket.common.exception.TooManyRequestsException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Скользящее окно неудачных входов: 5 попыток за 15 минут на один e-mail.
 */
@Component
public class LoginAttemptLimiter {

    private final ConcurrentHashMap<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int maxAttempts;
    private final java.time.Duration window;

    public LoginAttemptLimiter(Clock clock, SecurityProperties properties) {
        this.clock = clock;
        this.maxAttempts = properties.loginMaxAttempts();
        this.window = properties.loginWindow();
    }

    public void checkAllowed(String email) {
        Deque<Instant> deque = attempts.computeIfAbsent(email, key -> new ArrayDeque<>());
        synchronized (deque) {
            prune(deque);
            if (deque.size() >= maxAttempts) {
                throw new TooManyRequestsException(
                        "Слишком много неудачных попыток входа. Повторите позже");
            }
        }
    }

    public void recordFailure(String email) {
        Deque<Instant> deque = attempts.computeIfAbsent(email, key -> new ArrayDeque<>());
        synchronized (deque) {
            prune(deque);
            deque.addLast(clock.instant());
        }
    }

    public void recordSuccess(String email) {
        attempts.remove(email);
    }

    private void prune(Deque<Instant> deque) {
        Instant threshold = clock.instant().minus(window);
        while (!deque.isEmpty() && deque.peekFirst().isBefore(threshold)) {
            deque.removeFirst();
        }
    }
}
