package by.ticketflow.ai.classification;

import by.ticketflow.ai.llm.LlmClient;
import by.ticketflow.ai.llm.LlmException;
import by.ticketflow.ai.llm.LlmResponse;
import by.ticketflow.ai.pii.PiiMasker;
import by.ticketflow.ai.prompt.Prompt;
import by.ticketflow.ai.prompt.PromptBuilder;
import by.ticketflow.contracts.AiAnalysisCompleted;
import by.ticketflow.contracts.AiAnalysisRequested;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * Классификация обращения: маскирование ПДн → промпт → LLM → разбор и проверка ответа.
 * Ошибка модели не выбрасывается наружу, а возвращается результатом со статусом FAILED:
 * ticket-service в этом случае маршрутизирует обращение по правилам.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClassificationService {

    public static final String TYPE = "classification";
    private static final int VALIDATION_ATTEMPTS = 2;

    private final PiiMasker masker;
    private final LlmClient llmClient;
    private final LlmResponseParser parser;
    private final MeterRegistry meters;

    public AiAnalysisCompleted classify(UUID requestEventId, AiAnalysisRequested request) {
        long started = System.nanoTime();
        Integer promptTokens = null;
        Integer completionTokens = null;
        String model = llmClient.model();
        String error;
        try {
            Prompt prompt = PromptBuilder.classification()
                    .categories(request.categories())
                    .subject(masker.mask(request.subject()))
                    .description(masker.mask(request.description()))
                    .build();
            error = "Ответ модели не прошёл проверку";
            for (int attempt = 1; attempt <= VALIDATION_ATTEMPTS; attempt++) {
                LlmResponse response = llmClient.complete(prompt);
                promptTokens = sum(promptTokens, response.promptTokens());
                completionTokens = sum(completionTokens, response.completionTokens());
                if (response.model() != null) {
                    model = response.model();
                }
                try {
                    ClassificationResult result = parser.parse(response.content(), request.categories());
                    long latency = finish(started, AiAnalysisCompleted.SUCCESS, promptTokens, completionTokens);
                    log.info("Ticket {} classified as {} / {} with confidence {} by {} in {} ms",
                            request.number(), result.categoryCode(), result.priority(), result.confidence(),
                            llmClient.provider(), latency);
                    return new AiAnalysisCompleted(
                            requestEventId, request.ticketId(), AiAnalysisCompleted.SUCCESS,
                            result.categoryId(), result.priority(), result.sentiment(), result.summary(),
                            result.confidence(), llmClient.provider(), model, latency,
                            promptTokens, completionTokens, null);
                } catch (LlmResponseValidationException exception) {
                    error = "Ответ модели не прошёл проверку: " + exception.getMessage();
                    log.warn("Ticket {}: invalid LLM response, attempt {} of {}: {}",
                            request.number(), attempt, VALIDATION_ATTEMPTS, exception.getMessage());
                }
            }
        } catch (LlmException exception) {
            error = exception.getMessage();
        } catch (IllegalStateException exception) {
            error = "Запрос на анализ составлен неверно: " + exception.getMessage();
        }
        long latency = finish(started, AiAnalysisCompleted.FAILED, promptTokens, completionTokens);
        log.warn("Ticket {} classification failed after {} ms: {}", request.number(), latency, error);
        return new AiAnalysisCompleted(
                requestEventId, request.ticketId(), AiAnalysisCompleted.FAILED,
                null, null, null, null, null, llmClient.provider(), model, latency,
                promptTokens, completionTokens, error);
    }

    private long finish(long startedNanos, String status, Integer promptTokens, Integer completionTokens) {
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedNanos);
        Counter.builder("ai.requests")
                .description("Запросы к ИИ")
                .tag("type", TYPE)
                .tag("status", status)
                .tag("provider", llmClient.provider())
                .register(meters)
                .increment();
        Timer.builder("ai.latency")
                .description("Длительность запроса к ИИ")
                .tag("type", TYPE)
                .register(meters)
                .record(elapsed);
        tokens("prompt", promptTokens);
        tokens("completion", completionTokens);
        return elapsed.toMillis();
    }

    private void tokens(String kind, Integer amount) {
        if (amount != null && amount > 0) {
            Counter.builder("ai.tokens")
                    .description("Израсходованные токены LLM")
                    .tag("kind", kind)
                    .register(meters)
                    .increment(amount);
        }
    }

    private static Integer sum(Integer total, Integer part) {
        if (part == null) {
            return total;
        }
        return total == null ? part : total + part;
    }
}
