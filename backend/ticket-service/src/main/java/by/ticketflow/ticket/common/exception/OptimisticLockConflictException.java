package by.ticketflow.ticket.common.exception;

import org.springframework.http.HttpStatus;

public class OptimisticLockConflictException extends BusinessException {

    public OptimisticLockConflictException(String message) {
        super("OPTIMISTIC_LOCK", HttpStatus.CONFLICT, message);
    }
}
