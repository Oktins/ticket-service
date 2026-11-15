package by.ticketflow.ai.llm;

/**
 * Модель недоступна: сеть, таймаут или ответ с ошибкой после всех повторов.
 * Сообщение не содержит тел запросов и ответов.
 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
