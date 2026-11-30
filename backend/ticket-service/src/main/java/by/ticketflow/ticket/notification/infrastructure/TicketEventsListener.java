package by.ticketflow.ticket.notification.infrastructure;

import by.ticketflow.contracts.EventJson;
import by.ticketflow.contracts.EventTypes;
import by.ticketflow.contracts.SlaBreached;
import by.ticketflow.contracts.SlaWarning;
import by.ticketflow.contracts.TicketAssigned;
import by.ticketflow.contracts.TicketCommentAdded;
import by.ticketflow.contracts.TicketCreated;
import by.ticketflow.contracts.TicketEscalated;
import by.ticketflow.contracts.TicketEvent;
import by.ticketflow.contracts.TicketStatusChanged;
import by.ticketflow.contracts.Topics;
import by.ticketflow.ticket.notification.application.NotificationService;
import by.ticketflow.ticket.notification.application.TelegramNotifications;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Потребитель событий обращений (группа {@code ticket-notifications}): превращает их в уведомления.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TicketEventsListener {

    public static final String GROUP = "ticket-notifications";

    private static final Map<String, Class<? extends TicketEvent>> PAYLOADS = Map.of(
            EventTypes.TICKET_CREATED, TicketCreated.class,
            EventTypes.TICKET_ASSIGNED, TicketAssigned.class,
            EventTypes.TICKET_STATUS_CHANGED, TicketStatusChanged.class,
            EventTypes.TICKET_COMMENT_ADDED, TicketCommentAdded.class,
            EventTypes.TICKET_ESCALATED, TicketEscalated.class,
            EventTypes.SLA_WARNING, SlaWarning.class,
            EventTypes.SLA_BREACHED, SlaBreached.class);

    private final NotificationService notificationService;
    private final TelegramNotifications telegram;

    @KafkaListener(topics = Topics.TICKET_EVENTS, groupId = GROUP)
    public void onTicketEvent(String message) {
        String eventType = EventJson.eventType(message);
        Class<? extends TicketEvent> payloadType = PAYLOADS.get(eventType);
        if (payloadType == null) {
            log.warn("Ticket event of unknown type {} ignored", eventType);
            return;
        }
        var envelope = EventJson.read(message, payloadType);
        int created = notificationService.handle(envelope);
        telegram.handle(envelope.payload());
        log.info("Ticket event {} {} produced {} notifications", eventType, envelope.eventId(), created);
    }
}
