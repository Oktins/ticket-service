package by.ticketflow.ticket.ticket.domain;

import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.exception.IllegalTransitionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TicketStateMachineTest {

    private final TicketStateMachine machine = new TicketStateMachine();

    @Test
    @DisplayName("Разрешённые переходы таблицы статусов")
    void transit_allowedTransitions_returnTargetStatus() {
        assertThat(machine.transit(cmd().action(TicketAction.ASSIGN).role(UserRole.SUPERVISOR).status(TicketStatus.NEW).build()))
                .isEqualTo(TicketStatus.ASSIGNED);
        assertThat(machine.transit(cmd().action(TicketAction.ASSIGN).role(UserRole.SUPERVISOR).status(TicketStatus.ASSIGNED).build()))
                .isEqualTo(TicketStatus.ASSIGNED);
        assertThat(machine.transit(cmd().action(TicketAction.ASSIGN).role(UserRole.SUPERVISOR).status(TicketStatus.IN_PROGRESS).build()))
                .isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(machine.transit(cmd().action(TicketAction.ASSIGN).role(UserRole.SUPERVISOR).status(TicketStatus.WAITING_CUSTOMER).build()))
                .isEqualTo(TicketStatus.WAITING_CUSTOMER);
        assertThat(machine.transit(cmd().action(TicketAction.TAKE).status(TicketStatus.NEW).build()))
                .isEqualTo(TicketStatus.ASSIGNED);
        assertThat(machine.transit(cmd().action(TicketAction.START).status(TicketStatus.ASSIGNED).build()))
                .isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(machine.transit(cmd().action(TicketAction.WAIT_CUSTOMER).status(TicketStatus.IN_PROGRESS).build()))
                .isEqualTo(TicketStatus.WAITING_CUSTOMER);
        assertThat(machine.transit(cmd().action(TicketAction.RESUME).status(TicketStatus.WAITING_CUSTOMER).build()))
                .isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(machine.transit(cmd().action(TicketAction.RESUME).status(TicketStatus.WAITING_CUSTOMER).role(UserRole.CLIENT).actor(1L).automatic(true).build()))
                .isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(machine.transit(cmd().action(TicketAction.RESOLVE).status(TicketStatus.IN_PROGRESS).build()))
                .isEqualTo(TicketStatus.RESOLVED);
        assertThat(machine.transit(cmd().action(TicketAction.CLOSE).status(TicketStatus.RESOLVED).role(UserRole.CLIENT).actor(1L).build()))
                .isEqualTo(TicketStatus.CLOSED);
        assertThat(machine.transit(cmd().action(TicketAction.REOPEN).status(TicketStatus.RESOLVED).role(UserRole.CLIENT).actor(1L).build()))
                .isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(machine.transit(cmd().action(TicketAction.CANCEL).status(TicketStatus.NEW).role(UserRole.CLIENT).actor(1L).build()))
                .isEqualTo(TicketStatus.CANCELLED);
        assertThat(machine.transit(cmd().action(TicketAction.CANCEL).status(TicketStatus.ASSIGNED).role(UserRole.CLIENT).actor(1L).build()))
                .isEqualTo(TicketStatus.CANCELLED);
        assertThat(machine.transit(cmd().action(TicketAction.ESCALATE).status(TicketStatus.NEW).role(UserRole.SUPERVISOR).build()))
                .isEqualTo(TicketStatus.NEW);
        assertThat(machine.transit(cmd().action(TicketAction.ESCALATE).status(TicketStatus.IN_PROGRESS).build()))
                .isEqualTo(TicketStatus.NEW);
    }

    @Test
    @DisplayName("Система назначает исполнителя только новому обращению")
    void assignBySystem_onlyFromNew() {
        assertThat(machine.assignBySystem(TicketStatus.NEW)).isEqualTo(TicketStatus.ASSIGNED);
        for (TicketStatus status : TicketStatus.values()) {
            if (status != TicketStatus.NEW) {
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> machine.assignBySystem(status))
                        .isInstanceOf(by.ticketflow.ticket.common.exception.IllegalTransitionException.class);
            }
        }
    }

    @Test
    void transit_startFromNew_rejected() {
        assertRejected(cmd().action(TicketAction.START).status(TicketStatus.NEW));
    }

    @Test
    void transit_closeFromInProgress_rejected() {
        assertRejected(cmd().action(TicketAction.CLOSE).status(TicketStatus.IN_PROGRESS).role(UserRole.CLIENT).actor(1L));
    }

    @Test
    void transit_reopenFromClosed_rejected() {
        assertRejected(cmd().action(TicketAction.REOPEN).status(TicketStatus.CLOSED).role(UserRole.CLIENT).actor(1L));
    }

    @Test
    void transit_cancelFromInProgress_rejected() {
        assertRejected(cmd().action(TicketAction.CANCEL).status(TicketStatus.IN_PROGRESS).role(UserRole.CLIENT).actor(1L));
    }

    @Test
    void transit_takeByClient_rejected() {
        assertRejected(cmd().action(TicketAction.TAKE).role(UserRole.CLIENT).actor(1L));
    }

    @Test
    void transit_takeByAgentOutsideGroup_rejected() {
        assertRejected(cmd().action(TicketAction.TAKE).inGroup(false));
    }

    @Test
    void transit_takeWhenLoadExceeded_rejected() {
        assertRejected(cmd().action(TicketAction.TAKE).withinLoad(false));
    }

    @Test
    void transit_startByNonAssignee_rejected() {
        assertRejected(cmd().action(TicketAction.START).status(TicketStatus.ASSIGNED).actor(99L));
    }

    @Test
    void transit_closeByAgent_rejected() {
        assertRejected(cmd().action(TicketAction.CLOSE).status(TicketStatus.RESOLVED));
    }

    @Test
    void transit_assignByAgent_rejected() {
        assertRejected(cmd().action(TicketAction.ASSIGN).role(UserRole.AGENT));
    }

    @Test
    void transit_assignFromResolvedClosedCancelled_rejected() {
        assertRejected(cmd().action(TicketAction.ASSIGN).role(UserRole.SUPERVISOR).status(TicketStatus.RESOLVED));
        assertRejected(cmd().action(TicketAction.ASSIGN).role(UserRole.SUPERVISOR).status(TicketStatus.CLOSED));
        assertRejected(cmd().action(TicketAction.ASSIGN).role(UserRole.SUPERVISOR).status(TicketStatus.CANCELLED));
    }

    @Test
    void transit_waitWithoutComment_rejected() {
        assertRejected(cmd().action(TicketAction.WAIT_CUSTOMER).status(TicketStatus.IN_PROGRESS).comment(false));
    }

    @Test
    void transit_resolveWithoutComment_rejected() {
        assertRejected(cmd().action(TicketAction.RESOLVE).status(TicketStatus.IN_PROGRESS).comment(false));
    }

    @Test
    void transit_reopenWithoutReason_rejected() {
        assertRejected(cmd().action(TicketAction.REOPEN).status(TicketStatus.RESOLVED).role(UserRole.CLIENT).actor(1L).reason(false));
    }

    @Test
    void transit_cancelWithoutReason_rejected() {
        assertRejected(cmd().action(TicketAction.CANCEL).role(UserRole.CLIENT).actor(1L).reason(false));
    }

    @Test
    void transit_escalateToSameGroup_rejected() {
        assertRejected(cmd().action(TicketAction.ESCALATE).status(TicketStatus.IN_PROGRESS).targetGroup(10L));
    }

    @Test
    void transit_escalateByAgentWhoIsNotAssignee_rejected() {
        assertRejected(cmd().action(TicketAction.ESCALATE).status(TicketStatus.NEW).actor(99L));
    }

    @Test
    void transit_takeFromAssigned_rejected() {
        assertRejected(cmd().action(TicketAction.TAKE).status(TicketStatus.ASSIGNED));
    }

    private void assertRejected(Cmd cmd) {
        assertThatThrownBy(() -> machine.transit(cmd.build()))
                .isInstanceOf(IllegalTransitionException.class);
    }

    private static Cmd cmd() {
        return new Cmd();
    }

    private static final class Cmd {
        private TicketAction action = TicketAction.TAKE;
        private TicketStatus status = TicketStatus.NEW;
        private UserRole role = UserRole.AGENT;
        private Long actorId = 2L;
        private boolean inGroup = true;
        private boolean withinLoad = true;
        private boolean comment = true;
        private boolean reason = true;
        private Long targetGroup = 11L;
        private boolean automatic;

        private Cmd action(TicketAction value) { action = value; return this; }
        private Cmd status(TicketStatus value) { status = value; return this; }
        private Cmd role(UserRole value) { role = value; return this; }
        private Cmd actor(Long value) { actorId = value; return this; }
        private Cmd inGroup(boolean value) { inGroup = value; return this; }
        private Cmd withinLoad(boolean value) { withinLoad = value; return this; }
        private Cmd comment(boolean value) { comment = value; return this; }
        private Cmd reason(boolean value) { reason = value; return this; }
        private Cmd targetGroup(Long value) { targetGroup = value; return this; }
        private Cmd automatic(boolean value) { automatic = value; return this; }

        private TransitionCommand build() {
            return new TransitionCommand(
                    action, status, 1L, 2L, 10L, role, actorId, inGroup, withinLoad,
                    comment, reason, targetGroup, true, true, automatic);
        }
    }
}
