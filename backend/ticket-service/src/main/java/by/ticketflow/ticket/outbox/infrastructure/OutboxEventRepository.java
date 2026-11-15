package by.ticketflow.ticket.outbox.infrastructure;

import by.ticketflow.ticket.outbox.domain.OutboxEvent;
import by.ticketflow.ticket.outbox.domain.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Пачка событий, готовых к отправке. {@code FOR UPDATE SKIP LOCKED} не даёт двум
     * публикаторам взять одну и ту же запись.
     */
    @Query(value = """
            SELECT *
            FROM outbox_events
            WHERE status = 'NEW'
              AND next_attempt_at <= :now
            ORDER BY created_at, id
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockBatch(Instant now, int batchSize);

    long countByStatus(OutboxStatus status);

    List<OutboxEvent> findByAggregateIdOrderByCreatedAtAsc(Long aggregateId);
}
