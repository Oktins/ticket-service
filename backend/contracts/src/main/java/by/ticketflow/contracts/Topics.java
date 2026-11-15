package by.ticketflow.contracts;

/**
 * Имена топиков Kafka (SPEC §7.4).
 */
public final class Topics {

    public static final String AI_ANALYSIS_REQUESTED = "ticket.ai-analysis.requested";
    public static final String AI_ANALYSIS_COMPLETED = "ticket.ai-analysis.completed";
    public static final String TICKET_EVENTS = "ticket.events";

    public static final String DLT_SUFFIX = ".DLT";
    public static final String AI_ANALYSIS_REQUESTED_DLT = AI_ANALYSIS_REQUESTED + DLT_SUFFIX;
    public static final String AI_ANALYSIS_COMPLETED_DLT = AI_ANALYSIS_COMPLETED + DLT_SUFFIX;
    public static final String TICKET_EVENTS_DLT = TICKET_EVENTS + DLT_SUFFIX;

    private Topics() {
    }

    public static String dlt(String topic) {
        return topic + DLT_SUFFIX;
    }
}
