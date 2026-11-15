package by.ticketflow.ai.api;

import by.ticketflow.ai.assist.AssistService;
import by.ticketflow.ai.assist.AssistUnavailableException;
import by.ticketflow.contracts.ReplyDraftRequest;
import by.ticketflow.contracts.ReplyDraftResponse;
import by.ticketflow.contracts.SelfServiceRequest;
import by.ticketflow.contracts.SelfServiceResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Внутренний REST для ticket-service (SPEC §7.3). Доступ — по заголовку {@code X-Internal-Api-Key}.
 */
@RestController
@RequestMapping("/internal/v1/ai")
@RequiredArgsConstructor
public class AssistController {

    private final AssistService assistService;

    @PostMapping("/reply-draft")
    public ReplyDraftResponse replyDraft(@RequestBody ReplyDraftRequest request) {
        if (request.ticketId() == null || isBlank(request.subject()) || isBlank(request.description())) {
            throw new IllegalArgumentException("Нужны ticketId, subject и description");
        }
        return assistService.replyDraft(request);
    }

    @PostMapping("/self-service")
    public SelfServiceResponse selfService(@RequestBody SelfServiceRequest request) {
        if (isBlank(request.question())) {
            throw new IllegalArgumentException("Нужен question");
        }
        return assistService.selfService(request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> badRequest(IllegalArgumentException exception) {
        return problem(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", exception.getMessage());
    }

    @ExceptionHandler(AssistUnavailableException.class)
    public ResponseEntity<Map<String, Object>> unavailable(AssistUnavailableException exception) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", exception.getMessage());
    }

    private static ResponseEntity<Map<String, Object>> problem(HttpStatus status, String code, String detail) {
        return ResponseEntity.status(status).body(Map.of(
                "status", status.value(), "code", code, "detail", detail == null ? "" : detail));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
