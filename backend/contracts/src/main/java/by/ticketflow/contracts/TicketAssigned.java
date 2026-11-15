package by.ticketflow.contracts;

/**
 * Назначен исполнитель. {@code routingMethod}: AI, RULES, TAKE или MANUAL.
 */
public record TicketAssigned(
        Long ticketId,
        String number,
        Long clientId,
        Long groupId,
        Long assigneeId,
        String priority,
        Long actorId,
        Long previousAssigneeId,
        String routingMethod) implements TicketEvent {
}
