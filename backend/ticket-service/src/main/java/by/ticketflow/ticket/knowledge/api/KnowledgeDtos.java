package by.ticketflow.ticket.knowledge.api;

import by.ticketflow.ticket.common.domain.ArticleStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class KnowledgeDtos {

    private KnowledgeDtos() {}

    public record ArticleInput(
            @NotBlank @Size(min = 5, max = 200) String title,
            @NotBlank @Size(min = 20, max = 20_000) String content,
            Long categoryId) {}

    public record ArticleSummary(Long id, String title, String excerpt, Long categoryId,
            String categoryName, Long authorId, String authorName, ArticleStatus status,
            Instant publishedAt, Instant updatedAt) {}

    public record ArticleDetails(Long id, String title, String content, Long categoryId,
            String categoryName, Long authorId, String authorName, ArticleStatus status,
            Instant publishedAt, Instant updatedAt) {}
}
