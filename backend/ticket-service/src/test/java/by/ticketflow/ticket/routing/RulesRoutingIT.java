package by.ticketflow.ticket.routing;

import by.ticketflow.contracts.EventTypes;
import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.outbox.domain.OutboxEvent;
import by.ticketflow.ticket.support.RoutingTestSupport;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.domain.TicketHistory;
import by.ticketflow.ticket.user.domain.UserAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ветка «ИИ выключен» (SPEC §7.5, резерв): маршрутизация по правилам сразу после коммита создания.
 */
@TestPropertySource(properties = "ticketflow.routing.after-commit-enabled=true")
class RulesRoutingIT extends RoutingTestSupport {

    @BeforeEach
    void disableAi() {
        settings.update("ai.enabled", "false", null);
    }

    @AfterEach
    void enableAi() {
        settings.update("ai.enabled", "true", null);
    }

    @Test
    @DisplayName("ai.enabled=false: назначение по правилам без запроса в Kafka")
    void create_withAiDisabled_routesByRulesAfterCommit() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount agent = createUser(UserRole.AGENT);
        join(agent, scope.group().getName());

        long id = createTicket(login(client.getEmail()),
                "Срочно нужен " + scope.keyword(), "Без " + scope.keyword() + " не могу продолжать работу.", null);

        // Маршрутизация выполняется синхронно после коммита, ждать нечего.
        Ticket routed = ticket(id);
        assertThat(routed.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(routed.getAssignee().getId()).isEqualTo(agent.getId());
        assertThat(routed.getCategory().getId()).isEqualTo(scope.categoryId());
        assertThat(routed.getSupportGroup().getId()).isEqualTo(scope.group().getId());
        assertThat(outboxRepository.findByAggregateIdOrderByCreatedAtAsc(id))
                .extracting(OutboxEvent::getEventType)
                .contains(EventTypes.TICKET_CREATED, EventTypes.TICKET_ASSIGNED)
                .doesNotContain(EventTypes.AI_ANALYSIS_REQUESTED);
        assertThat(suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id)).isEmpty();
        assertThat(historyRepository.findByTicketIdOrderByCreatedAtAsc(id))
                .filteredOn(event -> event.getEventType() == HistoryEventType.ASSIGNED)
                .singleElement().extracting(TicketHistory::getComment).isEqualTo("правила");
    }
}
