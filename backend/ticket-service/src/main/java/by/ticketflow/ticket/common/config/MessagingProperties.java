package by.ticketflow.ticket.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Настройки обмена через Kafka: повторы потребителей и таймауты.
 *
 * @param retryInitialInterval пауза перед первым повтором обработки сообщения
 * @param retryMultiplier      множитель паузы (1 → 2 → 4 с)
 * @param retryMaxAttempts     число повторов до отправки в DLT
 * @param sendTimeout          сколько ждать подтверждения брокера при отправке
 * @param healthTimeout        таймаут проверки доступности брокера
 */
@ConfigurationProperties(prefix = "ticketflow.kafka")
public record MessagingProperties(
        @DefaultValue("1s") Duration retryInitialInterval,
        @DefaultValue("2.0") double retryMultiplier,
        @DefaultValue("3") int retryMaxAttempts,
        @DefaultValue("5s") Duration sendTimeout,
        @DefaultValue("3s") Duration healthTimeout) {
}
