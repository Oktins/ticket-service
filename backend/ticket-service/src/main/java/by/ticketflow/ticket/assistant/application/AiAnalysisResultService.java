package by.ticketflow.ticket.assistant.application;

import by.ticketflow.contracts.AiAnalysisCompleted;
import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.EventFormatException;
import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.assistant.domain.Sentiment;
import by.ticketflow.ticket.assistant.infrastructure.AiSuggestionRepository;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.routing.application.RoutingService;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;

/**
 * Обработка результата ИИ-анализа: сохранение подсказки и запуск алгоритма 1.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAnalysisResultService {

    private final AiSuggestionRepository suggestions;
    private final TicketRepository tickets;
    private final CatalogAdminService catalog;
    private final RoutingService routingService;
    private final Clock clock;

    /**
     * Идемпотентно по {@code eventId}: повтор сообщения не создаёт вторую подсказку и не переназначает обращение.
     * Подсказка и маршрутизация фиксируются одной транзакцией.
     */
    @Transactional
    public void handle(EventEnvelope<AiAnalysisCompleted> envelope) {
        if (suggestions.existsBySourceEventId(envelope.eventId())) {
            log.info("AI analysis event {} already processed, skipped", envelope.eventId());
            return;
        }
        AiAnalysisCompleted result = envelope.payload();
        if (result.ticketId() == null) {
            throw new EventFormatException("В результате анализа нет ticketId");
        }
        Ticket ticket = tickets.findDetailedById(result.ticketId())
                .orElseThrow(() -> new EventFormatException("Обращение из результата анализа не найдено"));

        AiSuggestion suggestion = new AiSuggestion();
        suggestion.setTicket(ticket);
        suggestion.setType(AiSuggestionType.CLASSIFICATION);
        suggestion.setProvider(clip(result.provider(), 30));
        suggestion.setModel(clip(result.model(), 100));
        suggestion.setLatencyMs(result.latencyMs() == null ? null : (int) Math.min(result.latencyMs(), Integer.MAX_VALUE));
        suggestion.setPromptTokens(result.promptTokens());
        suggestion.setCompletionTokens(result.completionTokens());
        suggestion.setSourceEventId(envelope.eventId());
        suggestion.setCreatedAt(clock.instant());
        String problem = result.successful() ? fill(suggestion, result) : clip(result.errorMessage(), 1000);
        if (result.successful() && problem == null) {
            suggestion.setStatus(AiSuggestionStatus.PENDING);
        } else {
            suggestion.setStatus(AiSuggestionStatus.FAILED);
            suggestion.setErrorMessage(problem == null ? "ИИ не вернул результат" : problem);
        }
        suggestions.save(suggestion);

        if (ticket.getStatus() == TicketStatus.NEW && ticket.getAssignee() == null) {
            routingService.route(ticket, suggestion);
        } else {
            // Агент взял обращение раньше, чем пришёл ответ ИИ: подсказка остаётся для его решения.
            log.info("Ticket {} is already {}, AI suggestion kept without routing",
                    ticket.getNumber(), ticket.getStatus());
        }
    }

    /** Переносит поля успешного результата; возвращает описание проблемы, если результат некорректен. */
    private String fill(AiSuggestion suggestion, AiAnalysisCompleted result) {
        Priority priority = enumValue(Priority.class, result.priority());
        Double confidence = result.confidence();
        if (priority == null || confidence == null || confidence.isNaN() || confidence < 0 || confidence > 1) {
            return "Результат ИИ не соответствует контракту";
        }
        suggestion.setSuggestedCategory(catalog.findCategory(result.categoryId()).orElse(null));
        suggestion.setSuggestedPriority(priority);
        suggestion.setSentiment(enumValue(Sentiment.class, result.sentiment()));
        suggestion.setSummary(result.summary());
        suggestion.setConfidence(BigDecimal.valueOf(confidence).setScale(3, RoundingMode.HALF_UP));
        return null;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String clip(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
