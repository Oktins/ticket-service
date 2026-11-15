package by.ticketflow.contracts;

import java.util.List;

/**
 * Черновик ответа клиенту, подготовленный ИИ.
 */
public record ReplyDraftResponse(
        String text,
        List<Long> usedArticleIds,
        String provider,
        String model,
        Long latencyMs,
        Integer promptTokens,
        Integer completionTokens) {
}
