package by.ticketflow.ticket.notification.application;

import java.util.List;

/**
 * Руководители группы: активные SUPERVISOR из её состава, а если таких нет — все активные руководители.
 */
@FunctionalInterface
public interface SupervisorDirectory {

    List<Long> supervisorsOf(Long groupId);
}
