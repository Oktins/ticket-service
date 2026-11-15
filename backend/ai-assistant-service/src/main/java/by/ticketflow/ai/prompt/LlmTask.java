package by.ticketflow.ai.prompt;

/**
 * Вид задачи для языковой модели. Значение совпадает с меткой {@code type} метрик.
 */
public enum LlmTask {
    CLASSIFICATION,
    REPLY_DRAFT,
    SELF_SERVICE
}
