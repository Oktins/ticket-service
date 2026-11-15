package by.ticketflow.ai.prompt;

/**
 * Готовый запрос к LLM: системная инструкция и сообщение пользователя.
 */
public record Prompt(String system, String user) {
}
