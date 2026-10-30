package by.ticketflow.ticket.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Базовое бизнес-исключение. Код и HTTP-статус читает общий обработчик ошибок.
 */
public abstract class BusinessException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    protected BusinessException(String code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
