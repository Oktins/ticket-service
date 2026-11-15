package by.ticketflow.contracts;

import java.time.Instant;
import java.util.UUID;

/**
 * Конверт события: {@code {eventId, eventType, occurredAt, version, payload}}.
 *
 * @param eventId    уникальный идентификатор события, по нему потребители отбрасывают дубликаты
 * @param eventType  тип события, см. {@link EventTypes}
 * @param occurredAt момент возникновения события
 * @param version    версия схемы payload
 * @param payload    содержимое события
 */
public record EventEnvelope<T>(UUID eventId, String eventType, Instant occurredAt, int version, T payload) {

    public static final int CURRENT_VERSION = 1;

    public static <T> EventEnvelope<T> of(String eventType, Instant occurredAt, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, occurredAt, CURRENT_VERSION, payload);
    }
}
