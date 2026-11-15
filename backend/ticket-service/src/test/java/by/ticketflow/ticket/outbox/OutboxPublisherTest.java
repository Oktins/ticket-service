package by.ticketflow.ticket.outbox;

import by.ticketflow.ticket.outbox.application.OutboxProperties;
import by.ticketflow.ticket.outbox.application.OutboxSender;
import by.ticketflow.ticket.outbox.domain.OutboxEvent;
import by.ticketflow.ticket.outbox.domain.OutboxStatus;
import by.ticketflow.ticket.outbox.infrastructure.OutboxEventRepository;
import by.ticketflow.ticket.outbox.infrastructure.OutboxPublisher;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxPublisherTest {

    private static final Instant NOW = Instant.parse("2026-11-16T09:00:00Z");

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final OutboxSender sender = mock(OutboxSender.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new OutboxPublisher(
                repository,
                sender,
                new OutboxProperties(true, 50, 10, 300),
                Clock.fixed(NOW, ZoneOffset.UTC),
                mock(TransactionTemplate.class),
                meters);
    }

    @Test
    @DisplayName("Успешная отправка: статус PUBLISHED, время публикации, ключ — id обращения")
    void publishBatch_success_marksPublished() throws Exception {
        OutboxEvent event = event(0);
        when(repository.lockBatch(NOW, 50)).thenReturn(List.of(event));

        int published = publisher.publishBatch();

        assertThat(published).isEqualTo(1);
        verify(sender).send("ticket.events", "42", event.getPayload());
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(event.getPublishedAt()).isEqualTo(NOW);
        assertThat(event.getAttempts()).isZero();
    }

    @Test
    @DisplayName("Ошибка отправки: попытка засчитана, следующая через 2^attempts секунд")
    void publishBatch_failure_schedulesRetryWithBackoff() throws Exception {
        OutboxEvent first = event(0);
        OutboxEvent third = event(2);
        when(repository.lockBatch(NOW, 50)).thenReturn(List.of(first)).thenReturn(List.of(third));
        doThrow(new TimeoutException("broker is down")).when(sender).send(anyString(), anyString(), anyString());

        publisher.publishBatch();
        publisher.publishBatch();

        assertThat(first.getStatus()).isEqualTo(OutboxStatus.NEW);
        assertThat(first.getAttempts()).isEqualTo(1);
        assertThat(first.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(2));
        assertThat(first.getLastError()).isEqualTo("TimeoutException: broker is down");
        assertThat(first.getPublishedAt()).isNull();
        assertThat(third.getAttempts()).isEqualTo(3);
        assertThat(third.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(8));
    }

    @Test
    @DisplayName("Задержка ограничена 300 секундами")
    void publishBatch_failure_capsDelay() throws Exception {
        OutboxEvent event = event(8);
        when(repository.lockBatch(NOW, 50)).thenReturn(List.of(event));
        doThrow(new IllegalStateException("no leader")).when(sender).send(anyString(), anyString(), anyString());

        publisher.publishBatch();

        assertThat(event.getAttempts()).isEqualTo(9);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.NEW);
        assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(300));
    }

    @Test
    @DisplayName("Десятая неудача переводит событие в FAILED")
    void publishBatch_tenthFailure_marksFailed() throws Exception {
        OutboxEvent event = event(9);
        Instant scheduled = event.getNextAttemptAt();
        when(repository.lockBatch(NOW, 50)).thenReturn(List.of(event));
        doThrow(new IllegalStateException("no leader")).when(sender).send(anyString(), anyString(), anyString());

        publisher.publishBatch();

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getAttempts()).isEqualTo(10);
        assertThat(event.getNextAttemptAt()).isEqualTo(scheduled);
    }

    @Test
    @DisplayName("После первой ошибки остальные события пачки не отправляются в этом проходе")
    void publishBatch_failure_stopsBatch() throws Exception {
        OutboxEvent failing = event(0);
        OutboxEvent waiting = event(0);
        when(repository.lockBatch(NOW, 50)).thenReturn(List.of(failing, waiting));
        doThrow(new IllegalStateException("no leader")).when(sender).send(anyString(), anyString(), eq(failing.getPayload()));

        int published = publisher.publishBatch();

        assertThat(published).isZero();
        verify(sender, times(1)).send(any(), any(), any());
        verify(sender, never()).send(anyString(), anyString(), eq(waiting.getPayload()));
        assertThat(waiting.getAttempts()).isZero();
        assertThat(waiting.getStatus()).isEqualTo(OutboxStatus.NEW);
    }

    @Test
    @DisplayName("Gauge outbox_pending показывает число записей NEW")
    void gauge_reportsPendingEvents() {
        when(repository.countByStatus(OutboxStatus.NEW)).thenReturn(7L);

        assertThat(meters.get(OutboxPublisher.PENDING_GAUGE).gauge().value()).isEqualTo(7.0);
    }

    private static OutboxEvent event(int attempts) {
        OutboxEvent event = new OutboxEvent();
        event.setId(UUID.randomUUID());
        event.setAggregateType(OutboxEvent.AGGREGATE_TICKET);
        event.setAggregateId(42L);
        event.setEventType("TicketCreated");
        event.setTopic("ticket.events");
        event.setPayload("{\"eventId\":\"" + event.getId() + "\"}");
        event.setStatus(OutboxStatus.NEW);
        event.setAttempts(attempts);
        event.setCreatedAt(NOW.minusSeconds(60));
        event.setNextAttemptAt(NOW.minusSeconds(1));
        return event;
    }
}
