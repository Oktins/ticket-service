package by.ticketflow.ticket.notification.infrastructure;

import by.ticketflow.ticket.notification.domain.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /**
     * Идемпотентная вставка: повтор события для того же получателя не создаёт вторую запись.
     *
     * @return 1, если уведомление создано; 0, если такое уже есть
     */
    @Modifying
    @Query(value = """
            INSERT INTO notifications (recipient_id, ticket_id, type, title, message, is_read, source_event_id, created_at)
            VALUES (:recipientId, :ticketId, :type, :title, :message, FALSE, :sourceEventId, :createdAt)
            ON CONFLICT (source_event_id, recipient_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(Long recipientId, Long ticketId, String type, String title, String message,
                       UUID sourceEventId, Instant createdAt);

    Page<Notification> findByRecipientId(Long recipientId, Pageable pageable);

    Page<Notification> findByRecipientIdAndReadFalse(Long recipientId, Pageable pageable);

    long countByRecipientIdAndReadFalse(Long recipientId);

    Optional<Notification> findByIdAndRecipientId(Long id, Long recipientId);

    List<Notification> findByTicketIdOrderByIdAsc(Long ticketId);

    @Modifying
    @Query("update Notification n set n.read = true, n.readAt = :now where n.recipientId = :recipientId and n.read = false")
    int markAllRead(Long recipientId, Instant now);
}
