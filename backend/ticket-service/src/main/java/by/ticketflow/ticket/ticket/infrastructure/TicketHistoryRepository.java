package by.ticketflow.ticket.ticket.infrastructure;

import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.ticket.domain.TicketHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TicketHistoryRepository extends JpaRepository<TicketHistory, Long> {

    List<TicketHistory> findByTicketIdOrderByCreatedAtAsc(Long ticketId);

    boolean existsByTicketIdAndEventType(Long ticketId, HistoryEventType eventType);

    List<TicketHistory> findByTicketIdAndEventTypeInOrderByCreatedAtAsc(Long ticketId, Collection<HistoryEventType> types);
}
