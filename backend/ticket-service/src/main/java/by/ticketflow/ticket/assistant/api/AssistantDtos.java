package by.ticketflow.ticket.assistant.api;

import by.ticketflow.ticket.assistant.domain.AiDecision;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.assistant.domain.Sentiment;
import by.ticketflow.ticket.common.domain.Priority;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class AssistantDtos {

    private AssistantDtos() {
    }

    @Schema(description = "Вопрос клиента ассистенту")
    public record AskRequest(@NotBlank @Size(min = 10, max = 2000) String question) {
    }

    public record ArticleResponse(Long id, String title, String excerpt) {
    }

    @Schema(description = "Ответ ассистента по базе знаний")
    public record AskResponse(Long suggestionId, String answer, List<ArticleResponse> articles, boolean suggestCreateTicket) {
    }

    public record AnswerFeedbackRequest(@NotNull Boolean helpful) {
    }

    public record AnswerFeedbackResponse(Long suggestionId, AiSuggestionStatus status, boolean helpful) {
    }

    @Schema(description = "Решение по подсказке ИИ; categoryId и priority нужны для MODIFY")
    public record DecisionRequest(@NotNull AiDecision decision, Long categoryId, Priority priority, Long version) {
    }

    @Schema(description = "Подсказка ИИ по обращению")
    public record AiSuggestionResponse(
            Long id,
            Long ticketId,
            AiSuggestionType type,
            AiSuggestionStatus status,
            Long suggestedCategoryId,
            String suggestedCategoryName,
            Priority suggestedPriority,
            Sentiment sentiment,
            String summary,
            String generatedText,
            BigDecimal confidence,
            String provider,
            String model,
            Integer latencyMs,
            String errorMessage,
            Long decidedBy,
            Instant decidedAt,
            Instant createdAt,
            @Schema(description = "Статьи, на которые опирается черновик; заполняется только в ответе на генерацию")
            List<ArticleResponse> articles) {
    }
}
