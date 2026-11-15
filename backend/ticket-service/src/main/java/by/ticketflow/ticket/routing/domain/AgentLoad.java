package by.ticketflow.ticket.routing.domain;

import java.time.Instant;

/**
 * Нагрузка агента группы.
 *
 * @param activeTickets  обращения агента в статусах ASSIGNED, IN_PROGRESS, WAITING_CUSTOMER
 * @param lastAssignedAt когда агент в последний раз получал обращение; {@code null} — никогда
 */
public record AgentLoad(Long agentId, long activeTickets, Instant lastAssignedAt) {
}
