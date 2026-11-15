package by.ticketflow.contracts;

/**
 * Статус изменён действием {@code action}.
 */
public record TicketStatusChanged(
        Long ticketId,
        String number,
        Long clientId,
        Long groupId,
        Long assigneeId,
        String priority,
        Long actorId,
        String oldStatus,
        String newStatus,
        String action) implements TicketEvent {
}
