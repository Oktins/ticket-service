package by.ticketflow.ticket.notification;

import by.ticketflow.contracts.SlaBreached;
import by.ticketflow.contracts.SlaWarning;
import by.ticketflow.contracts.TicketAssigned;
import by.ticketflow.contracts.TicketCommentAdded;
import by.ticketflow.contracts.TicketCreated;
import by.ticketflow.contracts.TicketEscalated;
import by.ticketflow.contracts.TicketStatusChanged;
import by.ticketflow.ticket.notification.application.NotificationDraft;
import by.ticketflow.ticket.notification.application.NotificationRecipientResolver;
import by.ticketflow.ticket.notification.domain.NotificationType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationRecipientResolverTest {

    private static final long TICKET = 7;
    private static final String NUMBER = "TF-000007";
    private static final long CLIENT = 100;
    private static final long AGENT = 200;
    private static final long OTHER_AGENT = 201;
    private static final long SUPERVISOR = 300;
    private static final long SECOND_SUPERVISOR = 301;
    private static final long GROUP = 1;
    private static final long NEW_GROUP = 2;
    private static final Instant DUE = Instant.parse("2026-11-17T15:00:00Z");

    private final NotificationRecipientResolver resolver = new NotificationRecipientResolver(
            groupId -> groupId == NEW_GROUP ? List.of(SUPERVISOR, SECOND_SUPERVISOR) : List.of(SUPERVISOR));

    @Test
    @DisplayName("TicketCreated: подтверждение клиенту")
    void created_notifiesClient() {
        List<NotificationDraft> drafts = resolver.resolve(
                new TicketCreated(TICKET, NUMBER, CLIENT, GROUP, null, "MEDIUM", CLIENT));

        assertThat(drafts).extracting(NotificationDraft::recipientId).containsExactly(CLIENT);
        assertThat(drafts.getFirst().type()).isEqualTo(NotificationType.TICKET_CREATED);
        assertThat(drafts.getFirst().title()).isEqualTo("TF-000007: обращение зарегистрировано");
    }

    @Test
    @DisplayName("TicketAssigned, первое назначение системой: исполнителю и клиенту")
    void assigned_firstAssignment_notifiesAssigneeAndClient() {
        List<NotificationDraft> drafts = resolver.resolve(
                new TicketAssigned(TICKET, NUMBER, CLIENT, GROUP, AGENT, "HIGH", null, null, "AI"));

        assertThat(drafts).extracting(NotificationDraft::recipientId).containsExactly(AGENT, CLIENT);
        assertThat(drafts).extracting(NotificationDraft::type).containsOnly(NotificationType.TICKET_ASSIGNED);
        assertThat(drafts.getFirst().title()).isEqualTo("TF-000007: назначено вам");
    }

    @Test
    @DisplayName("TicketAssigned, агент взял сам: только клиенту")
    void assigned_take_doesNotNotifyActor() {
        List<NotificationDraft> drafts = resolver.resolve(
                new TicketAssigned(TICKET, NUMBER, CLIENT, GROUP, AGENT, "MEDIUM", AGENT, null, "TAKE"));

        assertThat(drafts).extracting(NotificationDraft::recipientId).containsExactly(CLIENT);
    }

    @Test
    @DisplayName("TicketAssigned, переназначение: только новому исполнителю")
    void assigned_reassignment_notifiesOnlyNewAssignee() {
        List<NotificationDraft> drafts = resolver.resolve(
                new TicketAssigned(TICKET, NUMBER, CLIENT, GROUP, OTHER_AGENT, "MEDIUM", SUPERVISOR, AGENT, "MANUAL"));

        assertThat(drafts).extracting(NotificationDraft::recipientId).containsExactly(OTHER_AGENT);
    }

    @Test
    @DisplayName("TicketStatusChanged, действие сотрудника или системы: клиенту")
    void statusChanged_byStaffOrSystem_notifiesClient() {
        List<NotificationDraft> byAgent = resolver.resolve(new TicketStatusChanged(
                TICKET, NUMBER, CLIENT, GROUP, AGENT, "MEDIUM", AGENT, "IN_PROGRESS", "RESOLVED", "RESOLVE"));
        List<NotificationDraft> bySystem = resolver.resolve(new TicketStatusChanged(
                TICKET, NUMBER, CLIENT, GROUP, AGENT, "MEDIUM", null, "RESOLVED", "CLOSED", "CLOSE"));

        assertThat(byAgent).extracting(NotificationDraft::recipientId).containsExactly(CLIENT);
        assertThat(byAgent.getFirst().type()).isEqualTo(NotificationType.STATUS_CHANGED);
        assertThat(byAgent.getFirst().title()).isEqualTo("TF-000007: статус «Решено»");
        assertThat(byAgent.getFirst().message()).contains("«В работе» → «Решено»");
        assertThat(bySystem).extracting(NotificationDraft::recipientId).containsExactly(CLIENT);
    }

    @Test
    @DisplayName("TicketStatusChanged, действие клиента: исполнителю")
    void statusChanged_byClient_notifiesAssignee() {
        for (String action : List.of("REOPEN", "CANCEL", "CLOSE", "RESUME")) {
            List<NotificationDraft> drafts = resolver.resolve(new TicketStatusChanged(
                    TICKET, NUMBER, CLIENT, GROUP, AGENT, "MEDIUM", CLIENT, "RESOLVED", "IN_PROGRESS", action));

            assertThat(drafts).as(action).extracting(NotificationDraft::recipientId).containsExactly(AGENT);
        }
    }

    @Test
    @DisplayName("TicketStatusChanged, клиент отменил неназначенное обращение: уведомлять некого")
    void statusChanged_byClientWithoutAssignee_notifiesNobody() {
        assertThat(resolver.resolve(new TicketStatusChanged(
                TICKET, NUMBER, CLIENT, GROUP, null, "MEDIUM", CLIENT, "NEW", "CANCELLED", "CANCEL"))).isEmpty();
    }

    @Test
    @DisplayName("TicketCommentAdded PUBLIC: клиент ↔ исполнитель")
    void comment_public_notifiesOtherSide() {
        List<NotificationDraft> fromClient = resolver.resolve(new TicketCommentAdded(
                TICKET, NUMBER, CLIENT, GROUP, AGENT, "MEDIUM", CLIENT, 55L, "PUBLIC", "CLIENT"));
        List<NotificationDraft> fromAgent = resolver.resolve(new TicketCommentAdded(
                TICKET, NUMBER, CLIENT, GROUP, AGENT, "MEDIUM", AGENT, 56L, "PUBLIC", "AGENT"));
        List<NotificationDraft> fromClientUnassigned = resolver.resolve(new TicketCommentAdded(
                TICKET, NUMBER, CLIENT, GROUP, null, "MEDIUM", CLIENT, 57L, "PUBLIC", "CLIENT"));

        assertThat(fromClient).extracting(NotificationDraft::recipientId).containsExactly(AGENT);
        assertThat(fromClient.getFirst().type()).isEqualTo(NotificationType.NEW_COMMENT);
        assertThat(fromAgent).extracting(NotificationDraft::recipientId).containsExactly(CLIENT);
        assertThat(fromClientUnassigned).isEmpty();
    }

    @Test
    @DisplayName("TicketCommentAdded INTERNAL: исполнителю, если автор не он; клиенту никогда")
    void comment_internal_notifiesAssigneeOnly() {
        List<NotificationDraft> fromSupervisor = resolver.resolve(new TicketCommentAdded(
                TICKET, NUMBER, CLIENT, GROUP, AGENT, "MEDIUM", SUPERVISOR, 58L, "INTERNAL", "SUPERVISOR"));
        List<NotificationDraft> fromAssignee = resolver.resolve(new TicketCommentAdded(
                TICKET, NUMBER, CLIENT, GROUP, AGENT, "MEDIUM", AGENT, 59L, "INTERNAL", "AGENT"));

        assertThat(fromSupervisor).extracting(NotificationDraft::recipientId).containsExactly(AGENT);
        assertThat(fromAssignee).isEmpty();
    }

    @Test
    @DisplayName("TicketEscalated: руководителям новой группы, кроме автора")
    void escalated_notifiesSupervisorsOfNewGroup() {
        List<NotificationDraft> byAgent = resolver.resolve(
                new TicketEscalated(TICKET, NUMBER, CLIENT, NEW_GROUP, null, "MEDIUM", AGENT, GROUP, NEW_GROUP));
        List<NotificationDraft> bySupervisor = resolver.resolve(
                new TicketEscalated(TICKET, NUMBER, CLIENT, NEW_GROUP, null, "MEDIUM", SUPERVISOR, GROUP, NEW_GROUP));

        assertThat(byAgent).extracting(NotificationDraft::recipientId).containsExactly(SUPERVISOR, SECOND_SUPERVISOR);
        assertThat(byAgent).extracting(NotificationDraft::type).containsOnly(NotificationType.TICKET_ESCALATED);
        assertThat(bySupervisor).extracting(NotificationDraft::recipientId).containsExactly(SECOND_SUPERVISOR);
    }

    @Test
    @DisplayName("SlaWarning: исполнителю, а без исполнителя — руководителям группы")
    void slaWarning_notifiesAssigneeOrSupervisors() {
        List<NotificationDraft> assigned = resolver.resolve(
                new SlaWarning(TICKET, NUMBER, CLIENT, GROUP, AGENT, "HIGH", null, "RESOLUTION", DUE));
        List<NotificationDraft> unassigned = resolver.resolve(
                new SlaWarning(TICKET, NUMBER, CLIENT, GROUP, null, "HIGH", null, "FIRST_RESPONSE", DUE));

        assertThat(assigned).extracting(NotificationDraft::recipientId).containsExactly(AGENT);
        assertThat(assigned.getFirst().type()).isEqualTo(NotificationType.SLA_WARNING);
        assertThat(assigned.getFirst().message()).contains("срок решения");
        assertThat(unassigned).extracting(NotificationDraft::recipientId).containsExactly(SUPERVISOR);
        assertThat(unassigned.getFirst().message()).contains("срок первого ответа");
    }

    @Test
    @DisplayName("SlaBreached: исполнителю и руководителям группы, без дублей")
    void slaBreached_notifiesAssigneeAndSupervisors() {
        List<NotificationDraft> assigned = resolver.resolve(
                new SlaBreached(TICKET, NUMBER, CLIENT, GROUP, AGENT, "HIGH", null, "RESOLUTION", DUE));
        List<NotificationDraft> unassigned = resolver.resolve(
                new SlaBreached(TICKET, NUMBER, CLIENT, GROUP, null, "HIGH", null, "RESOLUTION", DUE));

        assertThat(assigned).extracting(NotificationDraft::recipientId).containsExactly(AGENT, SUPERVISOR);
        assertThat(assigned).extracting(NotificationDraft::type).containsOnly(NotificationType.SLA_BREACHED);
        assertThat(unassigned).extracting(NotificationDraft::recipientId).containsExactly(SUPERVISOR);
    }

    @Test
    @DisplayName("Тексты уведомлений содержат номер обращения")
    void drafts_containTicketNumber() {
        List<NotificationDraft> drafts = resolver.resolve(
                new TicketAssigned(TICKET, NUMBER, CLIENT, GROUP, AGENT, "HIGH", null, null, "RULES"));

        assertThat(drafts).allSatisfy(draft -> {
            assertThat(draft.title()).startsWith(NUMBER);
            assertThat(draft.message()).contains(NUMBER);
        });
    }
}
