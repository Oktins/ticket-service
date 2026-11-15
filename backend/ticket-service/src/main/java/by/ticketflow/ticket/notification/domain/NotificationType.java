package by.ticketflow.ticket.notification.domain;

public enum NotificationType {
    TICKET_CREATED,
    TICKET_ASSIGNED,
    STATUS_CHANGED,
    NEW_COMMENT,
    SLA_WARNING,
    SLA_BREACHED,
    TICKET_ESCALATED
}
