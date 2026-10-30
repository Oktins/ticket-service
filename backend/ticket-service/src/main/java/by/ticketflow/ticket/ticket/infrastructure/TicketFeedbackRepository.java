package by.ticketflow.ticket.ticket.infrastructure;

import by.ticketflow.ticket.ticket.domain.TicketFeedback;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TicketFeedbackRepository extends JpaRepository<TicketFeedback, Long> {

    Optional<TicketFeedback> findByTicketId(Long ticketId);

    boolean existsByTicketId(Long ticketId);
}
