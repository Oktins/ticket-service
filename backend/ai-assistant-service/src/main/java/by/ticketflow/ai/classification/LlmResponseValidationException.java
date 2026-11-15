package by.ticketflow.ai.classification;

/**
 * Ответ модели не соответствует требуемой форме. Сообщение не содержит текста ответа.
 */
public class LlmResponseValidationException extends RuntimeException {

    public LlmResponseValidationException(String message) {
        super(message);
    }
}
