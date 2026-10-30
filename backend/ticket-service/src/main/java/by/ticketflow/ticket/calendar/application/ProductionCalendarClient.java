package by.ticketflow.ticket.calendar.application;

/**
 * Порт загрузки производственного календаря. Адаптер — клиент isdayoff.ru.
 */
public interface ProductionCalendarClient {

    /**
     * Сырой ответ сервиса за год. Сетевые ошибки и HTTP 5xx уже исчерпали повторы.
     */
    String fetchYear(int year);
}
