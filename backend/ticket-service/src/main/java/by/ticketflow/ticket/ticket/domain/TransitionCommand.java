package by.ticketflow.ticket.ticket.domain;

import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;

/**
 * Вход конечного автомата: текущее состояние обращения и факты об исполнителе действия.
 * Флаги членства и лимита нагрузки считает прикладной сервис, автомат их только проверяет.
 */
public record TransitionCommand(
        TicketAction action,
        TicketStatus status,
        Long clientId,
        Long assigneeId,
        Long groupId,
        UserRole actorRole,
        Long actorId,
        boolean actorInGroup,
        boolean withinLoadLimit,
        boolean hasComment,
        boolean hasReason,
        Long targetGroupId,
        boolean targetAssigneeInGroup,
        boolean targetAssigneeIsAgent,
        boolean automatic
) {
}
