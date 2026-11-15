package by.ticketflow.ticket.ticket.application;

import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.exception.OptimisticLockConflictException;
import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.domain.TicketHistory;
import by.ticketflow.ticket.ticket.infrastructure.TicketHistoryRepository;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.EnumSet;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class TicketSupport {

    public static final Set<TicketStatus> ACTIVE_LOAD = EnumSet.of(
            TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_CUSTOMER);

    private final TicketRepository ticketRepository;
    private final EntityManager entityManager;
    private final by.ticketflow.ticket.admin.application.SettingsService settingsService;
    private final TicketHistoryRepository historyRepository;
    private final Clock clock;

    /** Запись в журнал событий обращения. {@code actorId = null} — действие системы. */
    public void history(Ticket ticket, HistoryEventType type, String oldValue, String newValue, Long actorId, String comment) {
        TicketHistory event = new TicketHistory();
        event.setTicket(ticket);
        event.setEventType(type);
        event.setOldValue(clip(oldValue, 100));
        event.setNewValue(clip(newValue, 100));
        event.setActorId(actorId);
        event.setComment(clip(comment, 1000));
        event.setCreatedAt(clock.instant());
        historyRepository.save(event);
    }

    public String nextNumber() {
        Object value = entityManager.createNativeQuery(
                        "SELECT 'TF-' || lpad(nextval('ticket_number_seq')::text, 6, '0')")
                .getSingleResult();
        return value.toString();
    }

    public boolean withinLoad(Long userId) {
        int limit = settingsService.getInt("routing.max_active_tickets_per_agent");
        return ticketRepository.countByAssignee_IdAndStatusIn(userId, ACTIVE_LOAD) < limit;
    }

    public static void checkVersion(Ticket ticket, Long version) {
        if (version != null && !version.equals(ticket.getVersion())) {
            throw new OptimisticLockConflictException("Обращение изменилось, обновите карточку и повторите действие");
        }
    }

    public static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    public static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
