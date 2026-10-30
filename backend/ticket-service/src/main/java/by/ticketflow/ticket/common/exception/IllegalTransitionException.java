package by.ticketflow.ticket.common.exception;

import org.springframework.http.HttpStatus;

public class IllegalTransitionException extends BusinessException {

    public IllegalTransitionException(String message) {
        super("ILLEGAL_TRANSITION", HttpStatus.CONFLICT, message);
    }
}
