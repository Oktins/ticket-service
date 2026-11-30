package by.ticketflow.ticket.ticket.application;

import by.ticketflow.contracts.AiAnalysisRequested;
import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.EventTypes;
import by.ticketflow.contracts.SlaBreached;
import by.ticketflow.contracts.SlaWarning;
import by.ticketflow.contracts.TicketAssigned;
import by.ticketflow.contracts.TicketCommentAdded;
import by.ticketflow.contracts.TicketCreated;
import by.ticketflow.contracts.TicketEscalated;
import by.ticketflow.contracts.TicketStatusChanged;
import by.ticketflow.contracts.Topics;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.outbox.application.OutboxEventRecorder;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.domain.TicketComment;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.util.Arrays;
import java.util.List;

/**
 * Собирает события обращения и записывает их в outbox в текущей транзакции.
 * Темы и тексты в события {@code ticket.events} не попадают.
 */
@Component
@RequiredArgsConstructor
public class TicketEventPublisher {

    private final OutboxEventRecorder recorder;
    private final Clock clock;
    private final MeterRegistry metrics;

    public void created(Ticket ticket, Long actorId) {
        ticketEvent(ticket, EventTypes.TICKET_CREATED, new TicketCreated(
                ticket.getId(), ticket.getNumber(), clientId(ticket), groupId(ticket), assigneeId(ticket),
                priority(ticket), actorId));
        afterCommit(() -> metrics.counter("tickets.created").increment());
    }

    public void aiAnalysisRequested(Ticket ticket, List<AiAnalysisRequested.CategoryRef> categories) {
        AiAnalysisRequested payload = new AiAnalysisRequested(
                ticket.getId(),
                ticket.getNumber(),
                ticket.getSubject(),
                ticket.getDescription(),
                categories,
                Arrays.stream(Priority.values()).map(Enum::name).toList());
        recorder.record(Topics.AI_ANALYSIS_REQUESTED, ticket.getId(),
                EventEnvelope.of(EventTypes.AI_ANALYSIS_REQUESTED, clock.instant(), payload));
    }

    public void assigned(Ticket ticket, Long previousAssigneeId, String routingMethod, Long actorId) {
        ticketEvent(ticket, EventTypes.TICKET_ASSIGNED, new TicketAssigned(
                ticket.getId(), ticket.getNumber(), clientId(ticket), groupId(ticket), assigneeId(ticket),
                priority(ticket), actorId, previousAssigneeId, routingMethod));
    }

    public void statusChanged(Ticket ticket, TicketStatus oldStatus, TicketAction action, Long actorId) {
        statusChanged(ticket, oldStatus, action.name(), actorId);
    }

    public void statusChanged(Ticket ticket, TicketStatus oldStatus, String action, Long actorId) {
        ticketEvent(ticket, EventTypes.TICKET_STATUS_CHANGED, new TicketStatusChanged(
                ticket.getId(), ticket.getNumber(), clientId(ticket), groupId(ticket), assigneeId(ticket),
                priority(ticket), actorId, oldStatus.name(), ticket.getStatus().name(), action));
        afterCommit(() -> metrics.counter("ticket.transitions", "action", action).increment());
    }

    public void commentAdded(Ticket ticket, TicketComment comment, UserRole authorRole, Long actorId) {
        ticketEvent(ticket, EventTypes.TICKET_COMMENT_ADDED, new TicketCommentAdded(
                ticket.getId(), ticket.getNumber(), clientId(ticket), groupId(ticket), assigneeId(ticket),
                priority(ticket), actorId, comment.getId(), comment.getVisibility().name(),
                authorRole == null ? null : authorRole.name()));
    }

    public void escalated(Ticket ticket, Long fromGroupId, Long toGroupId, Long actorId) {
        ticketEvent(ticket, EventTypes.TICKET_ESCALATED, new TicketEscalated(
                ticket.getId(), ticket.getNumber(), clientId(ticket), groupId(ticket), assigneeId(ticket),
                priority(ticket), actorId, fromGroupId, toGroupId));
    }

    public void slaBreached(Ticket ticket, String kind, java.time.Instant dueAt) {
        ticketEvent(ticket, EventTypes.SLA_BREACHED, new SlaBreached(
                ticket.getId(), ticket.getNumber(), clientId(ticket), groupId(ticket), assigneeId(ticket),
                priority(ticket), null, kind, dueAt));
    }

    public void slaWarning(Ticket ticket) {
        ticketEvent(ticket, EventTypes.SLA_WARNING, new SlaWarning(
                ticket.getId(), ticket.getNumber(), clientId(ticket), groupId(ticket), assigneeId(ticket),
                priority(ticket), null, "RESOLUTION", ticket.getResolutionDueAt()));
    }

    private void ticketEvent(Ticket ticket, String type, Object payload) {
        recorder.record(Topics.TICKET_EVENTS, ticket.getId(), EventEnvelope.of(type, clock.instant(), payload));
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private static Long clientId(Ticket ticket) {
        return ticket.getClient().getId();
    }

    private static Long groupId(Ticket ticket) {
        return ticket.getSupportGroup() == null ? null : ticket.getSupportGroup().getId();
    }

    private static Long assigneeId(Ticket ticket) {
        return ticket.getAssignee() == null ? null : ticket.getAssignee().getId();
    }

    private static String priority(Ticket ticket) {
        return ticket.getPriority().name();
    }
}
