package by.ticketflow.ticket.calendar.infrastructure;

import by.ticketflow.ticket.calendar.application.ProductionCalendarClient;
import by.ticketflow.ticket.common.config.CalendarProperties;
import by.ticketflow.ticket.common.exception.ExternalServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Адаптер isdayoff.ru. Два повтора с экспоненциальной паузой только для обрыва сети и HTTP 5xx.
 * Коды 100, 101 и 199 остаются в теле ответа и разбираются парсером без повтора.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IsDayOffClient implements ProductionCalendarClient {

    private final RestClient isDayOffRestClient;
    private final CalendarProperties properties;

    @Override
    public String fetchYear(int year) {
        int attempts = Math.max(properties.maxRetries(), 0) + 1;
        Duration backoff = properties.retryBackoff();
        RuntimeException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            long started = System.nanoTime();
            try {
                log.info("isdayoff request year={} attempt={}", year, attempt);
                String body = read(year);
                log.info("isdayoff response year={} bytes={} durationMs={}",
                        year, body.length(), (System.nanoTime() - started) / 1_000_000);
                return body;
            } catch (RetryableIsDayOffException exception) {
                last = exception;
                log.warn("isdayoff temporary failure year={} attempt={}: {}", year, attempt, exception.getMessage());
                if (attempt == attempts) {
                    break;
                }
                sleep(backoff);
                backoff = backoff.multipliedBy(2);
            }
        }
        throw new ExternalServiceUnavailableException(
                "Сервис isdayoff недоступен" + (last == null ? "" : ": " + last.getMessage()));
    }

    private String read(int year) {
        try {
            return isDayOffRestClient.get()
                    .uri(builder -> builder.path("/api/getdata")
                            .queryParam("year", year)
                            .queryParam("cc", "by")
                            .queryParam("pre", "1")
                            .build())
                    .exchange((request, response) -> {
                        String body = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
                        if (response.getStatusCode().is5xxServerError()) {
                            throw new RetryableIsDayOffException("HTTP " + response.getStatusCode().value());
                        }
                        return body;
                    });
        } catch (ResourceAccessException exception) {
            throw new RetryableIsDayOffException(exception.getMessage());
        }
    }

    private static void sleep(Duration backoff) {
        try {
            Thread.sleep(Math.max(backoff.toMillis(), 0));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ExternalServiceUnavailableException("Ожидание повтора isdayoff прервано");
        }
    }

    private static final class RetryableIsDayOffException extends RuntimeException {
        private RetryableIsDayOffException(String message) {
            super(message);
        }
    }
}
