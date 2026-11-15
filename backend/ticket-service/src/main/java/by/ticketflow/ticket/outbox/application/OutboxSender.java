package by.ticketflow.ticket.outbox.application;

/**
 * Порт отправки события в брокер. Реализация ждёт подтверждения брокера
 * и бросает исключение, если его нет.
 */
public interface OutboxSender {

    void send(String topic, String key, String payload) throws Exception;
}
