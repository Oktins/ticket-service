package by.ticketflow.ticket.outbox.application;

import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.EventJson;
import by.ticketflow.ticket.outbox.domain.OutboxEvent;
import by.ticketflow.ticket.outbox.domain.OutboxStatus;
import by.ticketflow.ticket.outbox.infrastructure.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Записывает событие в outbox в транзакции вызывающего кода.
 * {@code MANDATORY}: событие нельзя сохранить отдельно от изменения обращения.
 */
@Service
@RequiredArgsConstructor
public class OutboxEventRecorder {

    private final OutboxEventRepository repository;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String topic, Long ticketId, EventEnvelope<?> envelope) {
        Instant now = clock.instant();
        OutboxEvent event = new OutboxEvent();
        event.setId(envelope.eventId());
        event.setAggregateType(OutboxEvent.AGGREGATE_TICKET);
        event.setAggregateId(ticketId);
        event.setEventType(envelope.eventType());
        event.setTopic(topic);
        event.setPayload(EventJson.write(envelope));
        event.setStatus(OutboxStatus.NEW);
        event.setAttempts(0);
        event.setCreatedAt(now);
        event.setNextAttemptAt(now);
        repository.save(event);
    }
}
