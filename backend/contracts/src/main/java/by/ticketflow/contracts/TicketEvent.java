package by.ticketflow.contracts;

/**
 * Общие поля событий топика {@link Topics#TICKET_EVENTS}.
 * Темы и тексты обращений в события не входят: уведомлениям они не нужны.
 */
public interface TicketEvent {

    Long ticketId();

    String number();

    Long clientId();

    Long groupId();

    Long assigneeId();

    String priority();

    /** Автор действия; {@code null} — система. */
    Long actorId();
}
