package by.ticketflow.ticket.common.exception;

import org.springframework.http.HttpStatus;

public class ExternalServiceUnavailableException extends BusinessException {

    public ExternalServiceUnavailableException(String message) {
        super("EXTERNAL_SERVICE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, message);
    }

    protected ExternalServiceUnavailableException(String code, String message) {
        super(code, HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
