package by.ticketflow.ai.prompt;

/**
 * Готовый запрос к LLM: вид задачи, системная инструкция и сообщение пользователя.
 */
public record Prompt(LlmTask task, String system, String user) {

    public Prompt(String system, String user) {
        this(LlmTask.CLASSIFICATION, system, user);
    }
}
