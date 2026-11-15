package by.ticketflow.ticket.common.exception;

/**
 * ИИ-ассистент недоступен: HTTP 503 с кодом {@code AI_UNAVAILABLE}. Интерфейс предлагает ответить вручную.
 */
public class AiUnavailableException extends ExternalServiceUnavailableException {

    public AiUnavailableException(String message) {
        super("AI_UNAVAILABLE", message);
    }
}
