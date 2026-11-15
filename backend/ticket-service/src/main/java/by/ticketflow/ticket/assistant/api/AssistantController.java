package by.ticketflow.ticket.assistant.api;

import by.ticketflow.ticket.assistant.api.AssistantDtos.AiSuggestionResponse;
import by.ticketflow.ticket.assistant.api.AssistantDtos.AnswerFeedbackRequest;
import by.ticketflow.ticket.assistant.api.AssistantDtos.AnswerFeedbackResponse;
import by.ticketflow.ticket.assistant.api.AssistantDtos.AskRequest;
import by.ticketflow.ticket.assistant.api.AssistantDtos.AskResponse;
import by.ticketflow.ticket.assistant.api.AssistantDtos.DecisionRequest;
import by.ticketflow.ticket.assistant.application.AiSuggestionService;
import by.ticketflow.ticket.assistant.application.AssistantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "ИИ-ассистент", description = "Самообслуживание клиента, подсказки и черновики для сотрудников")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AssistantController {

    private final AssistantService assistantService;
    private final AiSuggestionService suggestionService;

    @Operation(summary = "Спросить ассистента: ответ по статьям базы знаний")
    @PreAuthorize("hasRole('CLIENT')")
    @PostMapping("/assistant/ask")
    public AskResponse ask(@Valid @RequestBody AskRequest request) {
        return assistantService.ask(request.question());
    }

    @Operation(summary = "Оценить ответ ассистента: помогло или нет")
    @PreAuthorize("hasRole('CLIENT')")
    @PostMapping("/assistant/answers/{id}/feedback")
    public AnswerFeedbackResponse feedback(@PathVariable Long id, @Valid @RequestBody AnswerFeedbackRequest request) {
        return assistantService.feedback(id, request.helpful());
    }

    @Operation(summary = "Подсказки ИИ по обращению, новые сверху")
    @GetMapping("/tickets/{id}/ai-suggestions")
    public List<AiSuggestionResponse> suggestions(@PathVariable Long id) {
        return suggestionService.list(id);
    }

    @Operation(summary = "Сгенерировать черновик ответа клиенту")
    @PostMapping("/tickets/{id}/ai/reply-draft")
    public ResponseEntity<AiSuggestionResponse> replyDraft(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(suggestionService.generateReplyDraft(id));
    }

    @Operation(summary = "Принять, изменить или отклонить подсказку ИИ")
    @PostMapping("/ai-suggestions/{id}/decision")
    public AiSuggestionResponse decide(@PathVariable Long id, @Valid @RequestBody DecisionRequest request) {
        return suggestionService.decide(id, request);
    }
}
