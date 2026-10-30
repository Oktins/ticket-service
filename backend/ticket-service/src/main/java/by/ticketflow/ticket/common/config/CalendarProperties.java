package by.ticketflow.ticket.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "ticketflow.calendar")
public record CalendarProperties(
        String baseUrl,
        Duration connectTimeout,
        Duration readTimeout,
        int maxRetries,
        Duration retryBackoff,
        boolean syncOnStartup,
        boolean resyncEnabled
) {
}
