package by.ticketflow.ticket.sla.application;

import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.SlaStatus;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.ticket.application.TicketEventPublisher;
import by.ticketflow.ticket.ticket.application.TicketSupport;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SlaMonitorService {

    private static final Set<TicketStatus> ACTIVE = EnumSet.of(
            TicketStatus.NEW, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS);

    private final TicketRepository tickets;
    private final TicketSupport history;
    private final TicketEventPublisher events;

    /** Повторно проверяет сроки и состояние в транзакции обращения. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<String> check(long ticketId, Instant now) {
        Ticket ticket = tickets.findById(ticketId).orElse(null);
        if (ticket == null || !ACTIVE.contains(ticket.getStatus()) || ticket.getSlaPausedAt() != null) {
            return List.of();
        }
        List<String> breaches = new ArrayList<>(2);
        if (ticket.getFirstRespondedAt() == null && !ticket.isFirstResponseBreached()
                && reached(ticket.getFirstResponseDueAt(), now)) {
            ticket.setFirstResponseBreached(true);
            history.history(ticket, HistoryEventType.SLA_BREACHED, null, "FIRST_RESPONSE", null, "срок первого ответа");
            events.slaBreached(ticket, "FIRST_RESPONSE", ticket.getFirstResponseDueAt());
            breaches.add("FIRST_RESPONSE");
        }
        if (ticket.getSlaStatus() != SlaStatus.BREACHED && reached(ticket.getResolutionDueAt(), now)) {
            Priority previous = ticket.getPriority();
            if (previous != Priority.CRITICAL) {
                Priority raised = Priority.values()[previous.ordinal() + 1];
                ticket.setPriority(raised);
                history.history(ticket, HistoryEventType.PRIORITY_CHANGED, previous.name(), raised.name(),
                        null, "автоэскалация по SLA");
            }
            SlaStatus previousSla = ticket.getSlaStatus();
            ticket.setSlaStatus(SlaStatus.BREACHED);
            if (ticket.getEscalationLevel() < Short.MAX_VALUE) {
                ticket.setEscalationLevel((short) (ticket.getEscalationLevel() + 1));
            }
            history.history(ticket, HistoryEventType.SLA_BREACHED, previousSla.name(), SlaStatus.BREACHED.name(),
                    null, "срок решения");
            events.slaBreached(ticket, "RESOLUTION", ticket.getResolutionDueAt());
            breaches.add("RESOLUTION");
        } else if (ticket.getSlaStatus() == SlaStatus.ON_TRACK && reached(ticket.getResolutionWarningAt(), now)) {
            ticket.setSlaStatus(SlaStatus.AT_RISK);
            history.history(ticket, HistoryEventType.SLA_WARNING, SlaStatus.ON_TRACK.name(),
                    SlaStatus.AT_RISK.name(), null, "приближается срок решения");
            events.slaWarning(ticket);
        }
        return breaches;
    }

    private static boolean reached(Instant deadline, Instant now) {
        return deadline != null && !now.isBefore(deadline);
    }
}
