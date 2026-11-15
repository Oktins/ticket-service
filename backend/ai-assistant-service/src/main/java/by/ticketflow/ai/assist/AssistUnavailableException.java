package by.ticketflow.ai.assist;

/**
 * Модель не дала пригодного ответа. Сообщение не содержит тел запросов и ответов.
 */
public class AssistUnavailableException extends RuntimeException {

    public AssistUnavailableException(String message) {
        super(message);
    }
}
