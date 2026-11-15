package by.ticketflow.contracts;

/**
 * Значения поля {@code eventType} конверта.
 */
public final class EventTypes {

    public static final String AI_ANALYSIS_REQUESTED = "AiAnalysisRequested";
    public static final String AI_ANALYSIS_COMPLETED = "AiAnalysisCompleted";
    public static final String TICKET_CREATED = "TicketCreated";
    public static final String TICKET_ASSIGNED = "TicketAssigned";
    public static final String TICKET_STATUS_CHANGED = "TicketStatusChanged";
    public static final String TICKET_COMMENT_ADDED = "TicketCommentAdded";
    public static final String TICKET_ESCALATED = "TicketEscalated";
    public static final String SLA_WARNING = "SlaWarning";
    public static final String SLA_BREACHED = "SlaBreached";

    private EventTypes() {
    }
}
