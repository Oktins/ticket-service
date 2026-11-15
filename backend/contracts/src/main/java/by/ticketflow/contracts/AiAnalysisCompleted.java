package by.ticketflow.contracts;

import java.util.UUID;

/**
 * Результат ИИ-анализа (топик {@link Topics#AI_ANALYSIS_COMPLETED}).
 * При {@code status = FAILED} заполнены только служебные поля и {@code errorMessage}.
 */
public record AiAnalysisCompleted(
        UUID requestEventId,
        Long ticketId,
        String status,
        Long categoryId,
        String priority,
        String sentiment,
        String summary,
        Double confidence,
        String provider,
        String model,
        Long latencyMs,
        Integer promptTokens,
        Integer completionTokens,
        String errorMessage) {

    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";

    public boolean successful() {
        return SUCCESS.equals(status);
    }
}
