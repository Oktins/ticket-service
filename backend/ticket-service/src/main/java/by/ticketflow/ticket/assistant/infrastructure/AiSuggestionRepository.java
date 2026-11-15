package by.ticketflow.ticket.assistant.infrastructure;

import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AiSuggestionRepository extends JpaRepository<AiSuggestion, Long> {

    boolean existsBySourceEventId(UUID sourceEventId);

    boolean existsByTicket_IdAndTypeAndStatusIn(Long ticketId, AiSuggestionType type, Collection<AiSuggestionStatus> statuses);

    List<AiSuggestion> findByTicket_IdOrderByCreatedAtAsc(Long ticketId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "suggestedCategory")
    List<AiSuggestion> findByTicket_IdOrderByCreatedAtDescIdDesc(Long ticketId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"ticket", "suggestedCategory", "suggestedCategory.defaultGroup"})
    java.util.Optional<AiSuggestion> findWithTicketById(Long id);

    java.util.Optional<AiSuggestion> findByIdAndTypeAndRequestedBy(Long id, AiSuggestionType type, Long requestedBy);
}
