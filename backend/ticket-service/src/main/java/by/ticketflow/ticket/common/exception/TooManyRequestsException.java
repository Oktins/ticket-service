package by.ticketflow.ticket.common.exception;

import org.springframework.http.HttpStatus;

public class TooManyRequestsException extends BusinessException {

    public TooManyRequestsException(String message) {
        super("TOO_MANY_REQUESTS", HttpStatus.TOO_MANY_REQUESTS, message);
    }
}
