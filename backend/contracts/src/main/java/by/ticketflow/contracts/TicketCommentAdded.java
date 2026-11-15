package by.ticketflow.contracts;

/**
 * Добавлен комментарий. Текст комментария в событие не входит.
 */
public record TicketCommentAdded(
        Long ticketId,
        String number,
        Long clientId,
        Long groupId,
        Long assigneeId,
        String priority,
        Long actorId,
        Long commentId,
        String visibility,
        String authorRole) implements TicketEvent {
}
