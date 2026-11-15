package by.ticketflow.ai.metrics;

import by.ticketflow.ai.prompt.LlmTask;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Метрики запросов к ИИ: {@code ai_requests_total{type,status,provider}},
 * {@code ai_latency_seconds{type}}, {@code ai_tokens_total{kind}}.
 */
@Component
@RequiredArgsConstructor
public class AiMetrics {

    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";

    private final MeterRegistry meters;

    /**
     * @return длительность запроса в миллисекундах
     */
    public long record(LlmTask task, String status, String provider, long startedNanos,
                       Integer promptTokens, Integer completionTokens) {
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedNanos);
        Counter.builder("ai.requests")
                .description("Запросы к ИИ")
                .tag("type", task.name())
                .tag("status", status)
                .tag("provider", provider)
                .register(meters)
                .increment();
        Timer.builder("ai.latency")
                .description("Длительность запроса к ИИ")
                .tag("type", task.name())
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
}
