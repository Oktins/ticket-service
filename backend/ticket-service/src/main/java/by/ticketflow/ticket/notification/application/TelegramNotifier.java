package by.ticketflow.ticket.notification.application;

public interface TelegramNotifier {

    boolean configured();

    void send(String chatId, String message);
}
