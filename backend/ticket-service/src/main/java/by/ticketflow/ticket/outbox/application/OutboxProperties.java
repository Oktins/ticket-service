package by.ticketflow.ticket.outbox.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Настройки публикатора outbox.
 *
 * @param enabled         включён ли публикатор по расписанию
 * @param batchSize       сколько событий отправляется за один проход
 * @param maxAttempts     после стольких неудач событие получает статус FAILED
 * @param maxDelaySeconds верхняя граница задержки между попытками
 */
@ConfigurationProperties(prefix = "ticketflow.outbox")
public record OutboxProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("50") int batchSize,
        @DefaultValue("10") int maxAttempts,
        @DefaultValue("300") long maxDelaySeconds) {
}
