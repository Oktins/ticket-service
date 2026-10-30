package by.ticketflow.ticket.common.exception;

import org.springframework.http.HttpStatus;

public class BusinessRuleViolationException extends BusinessException {

    public BusinessRuleViolationException(String message) {
        super("BUSINESS_RULE_VIOLATION", HttpStatus.UNPROCESSABLE_CONTENT, message);
    }
}
