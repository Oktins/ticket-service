package by.ticketflow.ticket.common.exception;

import org.springframework.http.HttpStatus;

public class AccessDeniedBusinessException extends BusinessException {

    public AccessDeniedBusinessException(String message) {
        super("FORBIDDEN", HttpStatus.FORBIDDEN, message);
    }
}
