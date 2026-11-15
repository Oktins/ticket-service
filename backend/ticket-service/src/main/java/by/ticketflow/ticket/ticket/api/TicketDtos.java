package by.ticketflow.ticket.ticket.api;

import by.ticketflow.ticket.common.domain.CommentVisibility;
import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.SlaStatus;
import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.TicketChannel;
import by.ticketflow.ticket.common.domain.TicketStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class TicketDtos {

    private TicketDtos() {
    }

    @Schema(description = "Новое обращение клиента")
    public record CreateTicketRequest(
            @NotBlank @Size(min = 5, max = 200) String subject,
            @NotBlank @Size(min = 10, max = 5000) String description,
            Long categoryId,
            @Schema(description = "Ответ ассистента, после которого клиент создаёт обращение; канал станет AI_ASSISTANT")
            Long assistantSuggestionId
    ) {

        public CreateTicketRequest(String subject, String description, Long categoryId) {
            this(subject, description, categoryId, null);
        }
    }

    public record TransitionRequest(
            @NotNull TicketAction action,
            @Size(max = 10000) String comment,
            @Size(max = 1000) String reason,
            Long version
    ) {
    }

    public record AssignRequest(@NotNull Long assigneeId, Long version) {
    }

    public record EscalateRequest(@NotNull Long groupId, @NotBlank @Size(max = 1000) String reason, Long version) {
    }

    public record ClassificationRequest(Long categoryId, Priority priority, @NotBlank @Size(max = 1000) String reason, Long version) {
    }

    public record CommentRequest(
            @NotBlank @Size(max = 10000) String body,
            @NotNull CommentVisibility visibility,
            Long aiSuggestionId
    ) {
    }

    public record FeedbackRequest(
            @NotNull @Min(1) @Max(5) Integer rating,
            @Size(max = 1000) String comment
    ) {
    }

    public record TicketSummaryResponse(
            Long id,
            String number,
            String subject,
            String description,
            TicketStatus status,
            Priority priority,
            TicketChannel channel,
            Long clientId,
            String clientName,
            Long categoryId,
            String categoryName,
            Long groupId,
            String groupName,
            Long assigneeId,
            String assigneeName,
            Long slaPolicyId,
            Instant firstResponseDueAt,
            Instant resolutionWarningAt,
            Instant resolutionDueAt,
            Instant firstRespondedAt,
            boolean firstResponseBreached,
            SlaStatus slaStatus,
            Instant slaPausedAt,
            int slaPausedMinutes,
            short escalationLevel,
            short reopenCount,
            Instant assignedAt,
            Instant resolvedAt,
            Instant closedAt,
            Long version,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record CommentResponse(
            Long id,
            Long authorId,
            String authorName,
            String body,
            CommentVisibility visibility,
            String source,
            Instant createdAt
    ) {
    }

    public record HistoryResponse(
            Long id,
            HistoryEventType eventType,
            String oldValue,
            String newValue,
            Long actorId,
            String actorName,
            String comment,
            Instant createdAt
    ) {
    }

    public record FeedbackResponse(short rating, String comment, Instant createdAt) {
    }

    public record TicketDetailsResponse(
            TicketSummaryResponse ticket,
            java.util.List<CommentResponse> comments,
            java.util.List<HistoryResponse> history,
            FeedbackResponse feedback
    ) {
    }
}
