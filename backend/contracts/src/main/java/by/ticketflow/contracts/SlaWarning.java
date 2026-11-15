package by.ticketflow.contracts;

import java.time.Instant;

/**
 * Срок SLA под угрозой. {@code kind}: FIRST_RESPONSE или RESOLUTION.
 */
public record SlaWarning(
        Long ticketId,
        String number,
        Long clientId,
        Long groupId,
        Long assigneeId,
        String priority,
        Long actorId,
        String kind,
        Instant dueAt) implements TicketEvent {
}
