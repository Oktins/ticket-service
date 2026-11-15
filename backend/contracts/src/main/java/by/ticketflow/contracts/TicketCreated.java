package by.ticketflow.contracts;

/**
 * Обращение создано.
 */
public record TicketCreated(
        Long ticketId,
        String number,
        Long clientId,
        Long groupId,
        Long assigneeId,
        String priority,
        Long actorId) implements TicketEvent {
}
