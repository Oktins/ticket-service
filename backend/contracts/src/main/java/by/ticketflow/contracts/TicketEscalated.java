package by.ticketflow.contracts;

/**
 * Обращение эскалировано в другую группу.
 */
public record TicketEscalated(
        Long ticketId,
        String number,
        Long clientId,
        Long groupId,
        Long assigneeId,
        String priority,
        Long actorId,
        Long fromGroupId,
        Long toGroupId) implements TicketEvent {
}
