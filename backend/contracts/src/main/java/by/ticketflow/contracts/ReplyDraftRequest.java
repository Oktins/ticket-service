package by.ticketflow.contracts;

import java.util.List;

/**
 * Запрос черновика ответа: {@code POST /internal/v1/ai/reply-draft} (SPEC §7.3).
 */
public record ReplyDraftRequest(
        Long ticketId,
        String subject,
        String description,
        List<Message> conversation,
        List<ArticleRef> articles) {

    public static final String ROLE_CLIENT = "CLIENT";
    public static final String ROLE_AGENT = "AGENT";

    /** Публичное сообщение переписки. {@code authorRole}: CLIENT или AGENT. */
    public record Message(String authorRole, String text) {
    }
}
