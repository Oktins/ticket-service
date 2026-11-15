package by.ticketflow.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Настройки обмена через Kafka: повторы потребителя и таймаут отправки.
 */
@ConfigurationProperties(prefix = "ticketflow.kafka")
public record MessagingProperties(
        @DefaultValue("1s") Duration retryInitialInterval,
        @DefaultValue("2.0") double retryMultiplier,
        @DefaultValue("3") int retryMaxAttempts,
        @DefaultValue("5s") Duration sendTimeout) {
}
