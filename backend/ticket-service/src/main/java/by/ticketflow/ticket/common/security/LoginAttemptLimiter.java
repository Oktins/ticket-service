package by.ticketflow.ticket.common.security;

import by.ticketflow.ticket.common.config.SecurityProperties;
import by.ticketflow.ticket.common.exception.TooManyRequestsException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Скользящее окно неудачных входов: 5 попыток за 15 минут на один e-mail.
 * Записи живут не дольше окна и ограничены по числу ключей, чтобы случайные адреса не растили память.
 */
@Component
public class LoginAttemptLimiter {

    private static final int MAX_KEYS = 10_000;

    private final Cache<String, Deque<Instant>> attempts;
    private final Clock clock;
    private final int maxAttempts;
    private final java.time.Duration window;

    public LoginAttemptLimiter(Clock clock, SecurityProperties properties) {
        this.clock = clock;
        this.maxAttempts = properties.loginMaxAttempts();
        this.window = properties.loginWindow();
        this.attempts = Caffeine.newBuilder()
                .expireAfterWrite(window)
                .maximumSize(MAX_KEYS)
                .ticker(() -> clock.instant().toEpochMilli() * 1_000_000L)
                .build();
    }

    public void checkAllowed(String email) {
        Deque<Instant> deque = attempts.getIfPresent(email);
        if (deque == null) {
            return;
        }
        synchronized (deque) {
            prune(deque);
            if (deque.size() >= maxAttempts) {
                throw new TooManyRequestsException(
                        "Слишком много неудачных попыток входа. Повторите позже");
            }
        }
    }

    public void recordFailure(String email) {
        Deque<Instant> deque = attempts.get(email, key -> new ArrayDeque<>());
        synchronized (deque) {
            prune(deque);
            deque.addLast(clock.instant());
        }
        attempts.put(email, deque);
    }

    public void recordSuccess(String email) {
        attempts.invalidate(email);
    }

    private void prune(Deque<Instant> deque) {
        Instant threshold = clock.instant().minus(window);
        while (!deque.isEmpty() && deque.peekFirst().isBefore(threshold)) {
            deque.removeFirst();
        }
    }
}
