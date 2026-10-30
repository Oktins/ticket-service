package by.ticketflow.ticket.ticket.api;

import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.SlaStatus;
import by.ticketflow.ticket.common.domain.TicketScope;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.ticket.api.TicketDtos.AssignRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.ClassificationRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.CommentRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.CommentResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.CreateTicketRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.EscalateRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.FeedbackRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.FeedbackResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.HistoryResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.TicketDetailsResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.TicketSummaryResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.TransitionRequest;
import by.ticketflow.ticket.ticket.application.TicketService;
import by.ticketflow.ticket.ticket.application.TicketSpecifications.Search;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@Tag(name = "Обращения", description = "Создание, очередь, жизненный цикл, переписка и оценка")
@RestController
@RequestMapping("/api/v1/tickets")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService ticketService;

    @Operation(summary = "Создать обращение")
    @PreAuthorize("hasRole('CLIENT')")
    @PostMapping
    public ResponseEntity<TicketDetailsResponse> create(@Valid @RequestBody CreateTicketRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ticketService.create(request));
    }

    @Operation(summary = "Список обращений с фильтрами, областью видимости и пагинацией")
    @GetMapping
    public PageResponse<TicketSummaryResponse> list(
            @RequestParam(required = false) List<TicketStatus> status,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long groupId,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) SlaStatus slaStatus,
            @RequestParam(required = false) TicketScope scope,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Instant createdFrom,
            @RequestParam(required = false) Instant createdTo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ticketService.list(
                new Search(status, priority, categoryId, groupId, assigneeId, slaStatus, scope, q, createdFrom, createdTo),
                page, size, sort);
    }

    @Operation(summary = "Карточка обращения")
    @GetMapping("/{id}")
    public TicketDetailsResponse get(@PathVariable Long id) {
        return ticketService.get(id);
    }

    @Operation(summary = "Сменить категорию и/или приоритет")
    @PreAuthorize("hasAnyRole('AGENT','SUPERVISOR')")
    @PatchMapping("/{id}/classification")
    public TicketDetailsResponse classify(@PathVariable Long id, @Valid @RequestBody ClassificationRequest request) {
        return ticketService.classify(id, request);
    }

    @Operation(summary = "Взять неназначенное обращение своей группы")
    @PreAuthorize("hasRole('AGENT')")
    @PostMapping("/{id}/take")
    public TicketDetailsResponse take(@PathVariable Long id, @RequestParam(required = false) Long version) {
        return ticketService.take(id, version);
    }

    @Operation(summary = "Назначить обращение агенту той же группы")
    @PreAuthorize("hasRole('SUPERVISOR')")
    @PostMapping("/{id}/assign")
    public TicketDetailsResponse assign(@PathVariable Long id, @Valid @RequestBody AssignRequest request) {
        return ticketService.assign(id, request);
    }

    @Operation(summary = "Выполнить переход статуса")
    @PostMapping("/{id}/transitions")
    public TicketDetailsResponse transition(@PathVariable Long id, @Valid @RequestBody TransitionRequest request) {
        return ticketService.transition(id, request);
    }

    @Operation(summary = "Эскалировать обращение в другую группу")
    @PreAuthorize("hasAnyRole('AGENT','SUPERVISOR')")
    @PostMapping("/{id}/escalate")
    public TicketDetailsResponse escalate(@PathVariable Long id, @Valid @RequestBody EscalateRequest request) {
        return ticketService.escalate(id, request);
    }

    @Operation(summary = "Переписка по обращению")
    @GetMapping("/{id}/comments")
    public List<CommentResponse> comments(@PathVariable Long id) {
        return ticketService.comments(id);
    }

    @Operation(summary = "Добавить комментарий")
    @PostMapping("/{id}/comments")
    public ResponseEntity<CommentResponse> addComment(@PathVariable Long id, @Valid @RequestBody CommentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ticketService.addComment(id, request));
    }

    @Operation(summary = "Хронология обращения")
    @GetMapping("/{id}/history")
    public List<HistoryResponse> history(@PathVariable Long id) {
        return ticketService.history(id);
    }

    @Operation(summary = "Оценить качество обслуживания")
    @PreAuthorize("hasRole('CLIENT')")
    @PostMapping("/{id}/feedback")
    public ResponseEntity<FeedbackResponse> feedback(@PathVariable Long id, @Valid @RequestBody FeedbackRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ticketService.feedback(id, request));
    }
}
