package by.ticketflow.ticket.common.support;

import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Один повтор операции при конфликте оптимистической блокировки.
 * Операция должна открывать собственную транзакцию: первая попытка откатывается целиком.
 */
public final class OptimisticRetry {

    private OptimisticRetry() {
    }

    public static void once(Runnable operation) {
        try {
            operation.run();
        } catch (ObjectOptimisticLockingFailureException conflict) {
            operation.run();
        }
    }
}
