package by.ticketflow.contracts;

/**
 * Сообщение нельзя разобрать как конверт события. Повторять обработку бессмысленно.
 */
public class EventFormatException extends RuntimeException {

    public EventFormatException(String message) {
        super(message);
    }

    public EventFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
