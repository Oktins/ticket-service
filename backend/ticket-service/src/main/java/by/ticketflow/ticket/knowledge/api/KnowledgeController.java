package by.ticketflow.ticket.knowledge.api;

import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.common.domain.ArticleStatus;
import by.ticketflow.ticket.knowledge.api.KnowledgeDtos.ArticleDetails;
import by.ticketflow.ticket.knowledge.api.KnowledgeDtos.ArticleInput;
import by.ticketflow.ticket.knowledge.api.KnowledgeDtos.ArticleSummary;
import by.ticketflow.ticket.knowledge.application.KnowledgeService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/kb/articles")
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeService knowledge;

    @Operation(summary = "Статьи базы знаний с поиском и фильтрами")
    @GetMapping
    public PageResponse<ArticleSummary> list(@RequestParam(required = false) String q,
            @RequestParam(required = false) Long categoryId, @RequestParam(required = false) ArticleStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return knowledge.list(q, categoryId, status, page, size, sort);
    }

    @Operation(summary = "Открыть статью базы знаний")
    @GetMapping("/{id}")
    public ArticleDetails get(@PathVariable long id) {
        return knowledge.get(id);
    }

    @Operation(summary = "Создать черновик статьи")
    @PreAuthorize("hasAnyRole('AGENT', 'SUPERVISOR')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ArticleDetails create(@RequestBody @Valid ArticleInput input) {
        return knowledge.create(input);
    }

    @Operation(summary = "Редактировать статью")
    @PreAuthorize("hasAnyRole('AGENT', 'SUPERVISOR')")
    @PutMapping("/{id}")
    public ArticleDetails update(@PathVariable long id, @RequestBody @Valid ArticleInput input) {
        return knowledge.update(id, input);
    }

    @Operation(summary = "Опубликовать черновик")
    @PreAuthorize("hasRole('SUPERVISOR')")
    @PostMapping("/{id}/publish")
    public ArticleDetails publish(@PathVariable long id) {
        return knowledge.publish(id);
    }

    @Operation(summary = "Архивировать статью")
    @PreAuthorize("hasRole('SUPERVISOR')")
    @PostMapping("/{id}/archive")
    public ArticleDetails archive(@PathVariable long id) {
        return knowledge.archive(id);
    }
}
