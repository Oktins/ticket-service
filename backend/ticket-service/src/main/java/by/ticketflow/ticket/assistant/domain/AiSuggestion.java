package by.ticketflow.ticket.assistant.domain;

import by.ticketflow.ticket.admin.domain.Category;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.ticket.domain.Ticket;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Подсказка ИИ: результат классификации, черновик ответа или ответ самообслуживания.
 */
@Getter
@Setter
@Entity
@Table(name = "ai_suggestions")
public class AiSuggestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id")
    private Ticket ticket;

    @Column(name = "requested_by")
    private Long requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AiSuggestionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private AiSuggestionStatus status;

    @Column
    private String question;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "suggested_category_id")
    private Category suggestedCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "suggested_priority", length = 10)
    private Priority suggestedPriority;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Sentiment sentiment;

    @Column
    private String summary;

    @Column(name = "generated_text")
    private String generatedText;

    @Column(precision = 4, scale = 3)
    private BigDecimal confidence;

    @Column
    private Boolean helpful;

    @Column(length = 30)
    private String provider;

    @Column(length = 100)
    private String model;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "source_event_id")
    private UUID sourceEventId;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public AiSuggestion() {
    }
}
