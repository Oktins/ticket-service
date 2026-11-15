package by.ticketflow.ticket.assistant;

import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.assistant.domain.Sentiment;
import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.AssistantTestSupport;
import by.ticketflow.ticket.support.MutableClock;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.domain.TicketHistory;
import by.ticketflow.ticket.user.domain.UserAccount;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AiDecisionIT extends AssistantTestSupport {

    @Test
    @DisplayName("PENDING + ACCEPT: предложенные категория и приоритет применяются, история «по подсказке ИИ»")
    void pending_accept_appliesSuggestion() throws Exception {
        Fixture fixture = fixture();
        AiSuggestion suggestion = classification(fixture.ticketId, AiSuggestionStatus.PENDING, fixture.other.categoryId(), Priority.HIGH);

        decide(fixture.agentToken, suggestion.getId(), "{\"decision\":\"ACCEPT\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.decidedBy").value(fixture.agent.getId()))
                .andExpect(jsonPath("$.suggestedCategoryId").value(fixture.other.categoryId()));

        Ticket ticket = ticket(fixture.ticketId);
        assertThat(ticket.getCategory().getId()).isEqualTo(fixture.other.categoryId());
        assertThat(ticket.getPriority()).isEqualTo(Priority.HIGH);
        assertThat(ticket.getSlaPolicy().getPriority()).isEqualTo(Priority.HIGH);
        assertThat(historyRepository.findByTicketIdOrderByCreatedAtAsc(fixture.ticketId))
                .filteredOn(event -> event.getEventType() == HistoryEventType.CATEGORY_CHANGED
                        || event.getEventType() == HistoryEventType.PRIORITY_CHANGED)
                .hasSize(2)
                .allSatisfy(event -> {
                    assertThat(event.getComment()).isEqualTo("по подсказке ИИ");
                    assertThat(event.getActorId()).isEqualTo(fixture.agent.getId());
                });
        assertThat(suggestionRepository.findById(suggestion.getId()).orElseThrow().getDecidedAt()).isNotNull();
    }

    @Test
    @DisplayName("PENDING + MODIFY с категорией другой группы для NEW: значения сотрудника и повторная маршрутизация")
    void pending_modify_reroutesNewTicket() throws Exception {
        Fixture fixture = fixture();
        UserAccount targetAgent = createUser(UserRole.AGENT);
        join(targetAgent, fixture.other.group().getName());
        AiSuggestion suggestion = classification(fixture.ticketId, AiSuggestionStatus.PENDING, fixture.scope.categoryId(), Priority.LOW);
        assertThat(ticket(fixture.ticketId).getStatus()).isEqualTo(TicketStatus.NEW);

        decide(fixture.agentToken, suggestion.getId(),
                "{\"decision\":\"MODIFY\",\"categoryId\":%d,\"priority\":\"CRITICAL\"}".formatted(fixture.other.categoryId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MODIFIED"));

        Ticket ticket = ticket(fixture.ticketId);
        assertThat(ticket.getCategory().getId()).isEqualTo(fixture.other.categoryId());
        assertThat(ticket.getPriority()).isEqualTo(Priority.CRITICAL);
        assertThat(ticket.getSupportGroup().getId()).isEqualTo(fixture.other.group().getId());
        assertThat(ticket.getAssignee().getId()).isEqualTo(targetAgent.getId());
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(ticket.getEscalationLevel()).isZero();
    }

    @Test
    @DisplayName("PENDING + REJECT: обращение не меняется; повторное решение — 409")
    void pending_reject_thenRepeatConflicts() throws Exception {
        Fixture fixture = fixture();
        AiSuggestion suggestion = classification(fixture.ticketId, AiSuggestionStatus.PENDING, fixture.other.categoryId(), Priority.HIGH);
        Long version = ticket(fixture.ticketId).getVersion();

        decide(fixture.agentToken, suggestion.getId(), "{\"decision\":\"REJECT\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        decide(fixture.agentToken, suggestion.getId(), "{\"decision\":\"ACCEPT\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        Ticket ticket = ticket(fixture.ticketId);
        assertThat(ticket.getCategory().getId()).isEqualTo(fixture.scope.categoryId());
        assertThat(ticket.getPriority()).isEqualTo(Priority.MEDIUM);
        assertThat(ticket.getVersion()).isEqualTo(version);
    }

    @Test
    @DisplayName("APPLIED: ACCEPT подтверждает без изменений, REJECT не откатывает значения, MODIFY применяет переданные")
    void applied_decisions() throws Exception {
        Fixture fixture = fixture();
        AiSuggestion confirm = classification(fixture.ticketId, AiSuggestionStatus.APPLIED, fixture.other.categoryId(), Priority.HIGH);
        AiSuggestion reject = classification(fixture.ticketId, AiSuggestionStatus.APPLIED, fixture.other.categoryId(), Priority.HIGH);
        AiSuggestion modify = classification(fixture.ticketId, AiSuggestionStatus.APPLIED, fixture.other.categoryId(), Priority.HIGH);
        Long version = ticket(fixture.ticketId).getVersion();

        decide(fixture.agentToken, confirm.getId(), "{\"decision\":\"ACCEPT\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        decide(fixture.agentToken, reject.getId(), "{\"decision\":\"REJECT\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        // Подсказка «автоприменена» записана вручную: категория обращения осталась исходной и не меняется.
        assertThat(ticket(fixture.ticketId).getCategory().getId()).isEqualTo(fixture.scope.categoryId());
        assertThat(ticket(fixture.ticketId).getVersion()).isEqualTo(version);

        decide(fixture.agentToken, modify.getId(), "{\"decision\":\"MODIFY\",\"priority\":\"LOW\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("MODIFIED"));
        assertThat(ticket(fixture.ticketId).getPriority()).isEqualTo(Priority.LOW);
        assertThat(ticket(fixture.ticketId).getCategory().getId()).isEqualTo(fixture.scope.categoryId());
    }

    @Test
    @DisplayName("Ограничения: MODIFY без значений, клиент, чужой агент, FAILED, устаревшая версия, черновик")
    void decision_restrictions() throws Exception {
        Fixture fixture = fixture();
        AiSuggestion pending = classification(fixture.ticketId, AiSuggestionStatus.PENDING, fixture.other.categoryId(), Priority.HIGH);
        AiSuggestion failed = classification(fixture.ticketId, AiSuggestionStatus.FAILED, null, null);
        AiSuggestion draft = suggestion(fixture.ticketId, AiSuggestionType.REPLY_DRAFT, AiSuggestionStatus.PENDING);
        draft.setGeneratedText("Здравствуйте!");
        suggestionRepository.save(draft);
        UserAccount foreignAgent = createUser(UserRole.AGENT);
        join(foreignAgent, fixture.other.group().getName());

        decide(fixture.agentToken, pending.getId(), "{\"decision\":\"MODIFY\"}").andExpect(status().isUnprocessableEntity());
        decide(fixture.clientToken, pending.getId(), "{\"decision\":\"ACCEPT\"}").andExpect(status().isForbidden());
        decide(login(foreignAgent.getEmail()), pending.getId(), "{\"decision\":\"ACCEPT\"}").andExpect(status().isForbidden());
        decide(fixture.agentToken, failed.getId(), "{\"decision\":\"REJECT\"}").andExpect(status().isUnprocessableEntity());
        decide(fixture.agentToken, pending.getId(), "{\"decision\":\"ACCEPT\",\"version\":999}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
        decide(fixture.agentToken, 9_999_999L, "{\"decision\":\"ACCEPT\"}").andExpect(status().isNotFound());
        decide(fixture.agentToken, pending.getId(), "{}").andExpect(status().isBadRequest());
        assertThat(suggestionRepository.findById(pending.getId()).orElseThrow().getStatus()).isEqualTo(AiSuggestionStatus.PENDING);

        decide(fixture.agentToken, draft.getId(), "{\"decision\":\"ACCEPT\"}").andExpect(status().isUnprocessableEntity());
        decide(fixture.agentToken, draft.getId(), "{\"decision\":\"REJECT\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        // Руководитель решает по обращению любой группы.
        decide(login(createUser(UserRole.SUPERVISOR).getEmail()), pending.getId(), "{\"decision\":\"REJECT\"}")
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Список подсказок: новые сверху, с названием категории; клиенту недоступен")
    void suggestions_listNewestFirst() throws Exception {
        Fixture fixture = fixture();
        AiSuggestion older = classification(fixture.ticketId, AiSuggestionStatus.FAILED, null, null);
        MutableClock.INSTANCE.plus(Duration.ofMinutes(1));
        AiSuggestion newer = classification(fixture.ticketId, AiSuggestionStatus.PENDING, fixture.other.categoryId(), Priority.HIGH);
        String categoryName = categoryRepository.findById(fixture.other.categoryId()).orElseThrow().getName();

        mockMvc.perform(get("/api/v1/tickets/" + fixture.ticketId + "/ai-suggestions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + fixture.agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(newer.getId()))
                .andExpect(jsonPath("$[0].type").value("CLASSIFICATION"))
                .andExpect(jsonPath("$[0].suggestedCategoryName").value(categoryName))
                .andExpect(jsonPath("$[0].suggestedPriority").value("HIGH"))
                .andExpect(jsonPath("$[0].sentiment").value("NEGATIVE"))
                .andExpect(jsonPath("$[0].summary").value("Краткое содержание"))
                .andExpect(jsonPath("$[0].confidence").value(0.62))
                .andExpect(jsonPath("$[0].provider").value("mock"))
                .andExpect(jsonPath("$[1].id").value(older.getId()))
                .andExpect(jsonPath("$[1].status").value("FAILED"))
                .andExpect(jsonPath("$[1].errorMessage").value("LLM ответил HTTP 503"));
        mockMvc.perform(get("/api/v1/tickets/" + fixture.ticketId + "/ai-suggestions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + fixture.clientToken))
                .andExpect(status().isForbidden());
    }

    private record Fixture(Scope scope, Scope other, UserAccount agent, String agentToken, String clientToken, long ticketId) {
    }

    /** Обращение NEW в группе {@code scope}; в группе нет агентов кроме того, кто принимает решения. */
    private Fixture fixture() throws Exception {
        Scope scope = newScope();
        Scope other = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount agent = createUser(UserRole.AGENT);
        join(agent, scope.group().getName());
        String clientToken = login(client.getEmail());
        long ticketId = createTicket(clientToken, "Нужна помощь", "Помогите разобраться с рабочим местом.", scope.categoryId());
        return new Fixture(scope, other, agent, login(agent.getEmail()), clientToken, ticketId);
    }

    private AiSuggestion classification(long ticketId, AiSuggestionStatus status, Long categoryId, Priority priority) {
        AiSuggestion suggestion = suggestion(ticketId, AiSuggestionType.CLASSIFICATION, status);
        if (categoryId != null) {
            suggestion.setSuggestedCategory(categoryRepository.findById(categoryId).orElseThrow());
            suggestion.setSuggestedPriority(priority);
            suggestion.setSentiment(Sentiment.NEGATIVE);
            suggestion.setSummary("Краткое содержание");
            suggestion.setConfidence(new BigDecimal("0.620"));
        } else {
            suggestion.setErrorMessage("LLM ответил HTTP 503");
        }
        return suggestionRepository.save(suggestion);
    }

    private AiSuggestion suggestion(long ticketId, AiSuggestionType type, AiSuggestionStatus status) {
        AiSuggestion suggestion = new AiSuggestion();
        suggestion.setTicket(ticketRepository.getReferenceById(ticketId));
        suggestion.setType(type);
        suggestion.setStatus(status);
        suggestion.setProvider("mock");
        suggestion.setModel("mock-keywords-v1");
        suggestion.setCreatedAt(MutableClock.INSTANCE.instant());
        return suggestionRepository.save(suggestion);
    }

    private ResultActions decide(String token, long suggestionId, String json) throws Exception {
        return mockMvc.perform(post("/api/v1/ai-suggestions/" + suggestionId + "/decision")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
}
