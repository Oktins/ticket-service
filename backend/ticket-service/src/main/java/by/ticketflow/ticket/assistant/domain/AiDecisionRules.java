package by.ticketflow.ticket.assistant.domain;

import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.exception.ConflictException;

/**
 * Правила решения сотрудника по подсказке ИИ (FR-18).
 *
 * <p>Классификация:</p>
 * <table>
 *   <tr><th>Статус подсказки</th><th>ACCEPT</th><th>MODIFY</th><th>REJECT</th></tr>
 *   <tr><td>PENDING</td><td>применить предложенные значения → ACCEPTED</td>
 *       <td>применить переданные значения → MODIFIED</td><td>→ REJECTED</td></tr>
 *   <tr><td>APPLIED (автоприменено)</td><td>подтверждение без изменений → ACCEPTED</td>
 *       <td>применить переданные значения → MODIFIED</td><td>→ REJECTED, значения не откатываются</td></tr>
 * </table>
 *
 * <p>Черновик ответа можно только отклонить: принимается он отправкой комментария.
 * Решение принимается один раз; повтор — конфликт.</p>
 */
public final class AiDecisionRules {

    /** Что сделать с обращением. */
    public enum Effect {
        /** Применить категорию и приоритет, предложенные ИИ. */
        APPLY_SUGGESTED,
        /** Применить категорию и приоритет, указанные сотрудником. */
        APPLY_GIVEN,
        /** Обращение не менять. */
        NONE
    }

    /** Итог решения: новый статус подсказки и действие над обращением. */
    public record Outcome(AiSuggestionStatus status, Effect effect) {
    }

    private AiDecisionRules() {
    }

    public static Outcome resolve(AiSuggestionType type, AiSuggestionStatus status, AiDecision decision) {
        switch (status) {
            case ACCEPTED, MODIFIED, REJECTED ->
                    throw new ConflictException("Решение по этой подсказке уже принято");
            case FAILED ->
                    throw new BusinessRuleViolationException("ИИ не дал результата: решать нечего");
            default -> {
            }
        }
        return switch (type) {
            case CLASSIFICATION -> classification(status, decision);
            case REPLY_DRAFT -> replyDraft(status, decision);
            case SELF_SERVICE ->
                    throw new BusinessRuleViolationException("Ответ ассистента оценивает клиент");
        };
    }

    private static Outcome classification(AiSuggestionStatus status, AiDecision decision) {
        boolean applied = status == AiSuggestionStatus.APPLIED;
        return switch (decision) {
            case ACCEPT -> new Outcome(AiSuggestionStatus.ACCEPTED, applied ? Effect.NONE : Effect.APPLY_SUGGESTED);
            case MODIFY -> new Outcome(AiSuggestionStatus.MODIFIED, Effect.APPLY_GIVEN);
            case REJECT -> new Outcome(AiSuggestionStatus.REJECTED, Effect.NONE);
        };
    }

    private static Outcome replyDraft(AiSuggestionStatus status, AiDecision decision) {
        if (status != AiSuggestionStatus.PENDING || decision != AiDecision.REJECT) {
            throw new BusinessRuleViolationException(
                    "Черновик можно только отклонить; принять его — значит отправить комментарий");
        }
        return new Outcome(AiSuggestionStatus.REJECTED, Effect.NONE);
    }
}
