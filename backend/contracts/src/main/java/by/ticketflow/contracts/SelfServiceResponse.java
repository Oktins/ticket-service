package by.ticketflow.contracts;

import java.util.List;

/**
 * Ответ ассистента на вопрос клиента. {@code suggestCreateTicket = true} — статьи вопрос не покрывают.
 */
public record SelfServiceResponse(
        String answer,
        Double confidence,
        boolean suggestCreateTicket,
        List<Long> usedArticleIds,
        String provider,
        String model,
        Long latencyMs) {
}
