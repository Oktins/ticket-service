package by.ticketflow.ticket.routing.application;

/**
 * Внутреннее событие приложения: обращение создано при выключенном ИИ
 * и после коммита должно быть маршрутизировано по правилам.
 */
public record TicketRoutingRequested(Long ticketId) {
}
