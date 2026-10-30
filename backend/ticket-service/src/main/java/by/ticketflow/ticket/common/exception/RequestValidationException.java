package by.ticketflow.ticket.common.exception;

import org.springframework.http.HttpStatus;

public class RequestValidationException extends BusinessException {

    public RequestValidationException(String message) {
        super("VALIDATION_ERROR", HttpStatus.BAD_REQUEST, message);
    }
}
