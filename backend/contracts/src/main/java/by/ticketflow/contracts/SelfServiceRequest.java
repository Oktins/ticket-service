package by.ticketflow.contracts;

import java.util.List;

/**
 * Вопрос клиента ассистенту: {@code POST /internal/v1/ai/self-service} (SPEC §7.3).
 */
public record SelfServiceRequest(String question, List<ArticleRef> articles) {
}
