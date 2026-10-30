package by.ticketflow.ticket.sla.application;

import by.ticketflow.ticket.common.domain.Priority;

public record SlaPolicyView(
        Long id,
        Priority priority,
        String name,
        int firstResponseMinutes,
        int resolutionMinutes,
        boolean active
) {
}
