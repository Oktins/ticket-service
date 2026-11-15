package by.ticketflow.ticket.assistant.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Настройки клиента ai-assistant-service (SPEC §7.3).
 *
 * @param maxRetries   число повторов на сетевые ошибки и ответы 5xx
 * @param retryBackoff пауза перед первым повтором, затем удваивается
 */
@ConfigurationProperties(prefix = "ticketflow.assistant")
public record AssistantProperties(
        @DefaultValue("http://localhost:8082") String baseUrl,
        @DefaultValue("") String apiKey,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("35s") Duration readTimeout,
        @DefaultValue("2") int maxRetries,
        @DefaultValue("1s") Duration retryBackoff,
        @DefaultValue("2s") Duration healthTimeout) {
}
