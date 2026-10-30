package by.ticketflow.ticket.common.domain;

public enum HistoryEventType {
    CREATED,
    STATUS_CHANGED,
    ASSIGNED,
    PRIORITY_CHANGED,
    CATEGORY_CHANGED,
    ESCALATED,
    SLA_WARNING,
    SLA_BREACHED,
    AI_APPLIED,
    REOPENED
}
