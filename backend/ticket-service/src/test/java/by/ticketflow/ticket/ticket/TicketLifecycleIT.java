package by.ticketflow.ticket.ticket;

import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import by.ticketflow.ticket.support.MutableClock;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TicketLifecycleIT extends IntegrationTestBase {

    /** Вторник 03.03.2026 14:00 Europe/Minsk. Константа SPEC §8, не вычислена тестом. */
    private static final Instant TUESDAY_14_00 = Instant.parse("2026-03-03T11:00:00Z");

    @Test
    @DisplayName("Основной путь: создание, взятие, ожидание клиента, решение и закрытие")
    void mainPath_createTakeWaitResolveClose() throws Exception {
        var client = createUser(UserRole.CLIENT);
        var agent = createUser(UserRole.AGENT);
        join(agent, "Первая линия");
        String clientToken = login(client.getEmail());
        String agentToken = login(agent.getEmail());
        long id = create(clientToken, "Не открывается почта", "С утра не приходят письма от коллег, проверьте ящик.");

        mockMvc.perform(post("/api/v1/tickets/" + id + "/take").header(HttpHeaders.AUTHORIZATION, auth(agentToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("ASSIGNED"));
        transition(agentToken, id, "{\"action\":\"START\"}");
        transition(agentToken, id, "{\"action\":\"WAIT_CUSTOMER\",\"comment\":\"Пришлите, пожалуйста, точный адрес ящика.\"}");
        comment(clientToken, id, "Адрес client@example.com, письма ждала вчера.");
        mockMvc.perform(get("/api/v1/tickets/" + id).header(HttpHeaders.AUTHORIZATION, auth(clientToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"));
        transition(agentToken, id, "{\"action\":\"RESOLVE\",\"comment\":\"Квота ящика очищена, письма снова доставляются.\"}");
        transition(clientToken, id, "{\"action\":\"CLOSE\"}")
                .andExpect(jsonPath("$.ticket.status").value("CLOSED"));
    }

    @Test
    @DisplayName("Пауза с понедельника 11:00 до вторника 11:00 переносит срок на вторник 14:00")
    void pauseAndResume_shiftsResolutionDueToTuesday14() throws Exception {
        MutableClock.INSTANCE.set(Instant.parse("2026-03-02T07:00:00Z"));
        var client = createUser(UserRole.CLIENT);
        var agent = createUser(UserRole.AGENT);
        join(agent, "Первая линия");
        String clientToken = login(client.getEmail());
        String agentToken = login(agent.getEmail());
        long id = create(clientToken, "Критичный доступ к порталу", "Не могу войти в портал после смены пароля, прошу проверить учётную запись.");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/tickets/" + id + "/classification")
                        .header(HttpHeaders.AUTHORIZATION, auth(agentToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"priority":"%s","reason":"Срок решения 4 часа"}
                                """.formatted(Priority.CRITICAL)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/take").header(HttpHeaders.AUTHORIZATION, auth(agentToken))).andExpect(status().isOk());
        transition(agentToken, id, "{\"action\":\"START\"}");

        MutableClock.INSTANCE.set(Instant.parse("2026-03-02T08:00:00Z"));
        agentToken = login(agent.getEmail());
        transition(agentToken, id, "{\"action\":\"WAIT_CUSTOMER\",\"comment\":\"Уточните, пожалуйста, текст ошибки на экране входа.\"}");

        MutableClock.INSTANCE.set(Instant.parse("2026-03-03T08:00:00Z"));
        clientToken = login(client.getEmail());
        comment(clientToken, id, "На экране написано, что пароль не подходит, хотя я его только сменила.");

        String body = mockMvc.perform(get("/api/v1/tickets/" + id).header(HttpHeaders.AUTHORIZATION, auth(clientToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.ticket.slaPausedMinutes").value(540))
                .andReturn().getResponse().getContentAsString();
        assertThat(Instant.parse(JsonPath.read(body, "$.ticket.resolutionDueAt"))).isEqualTo(TUESDAY_14_00);
    }

    @Test
    @DisplayName("Клиент переоткрывает решённое обращение")
    void reopen_fromResolved_returnsToInProgress() throws Exception {
        var client = createUser(UserRole.CLIENT);
        var agent = createUser(UserRole.AGENT);
        join(agent, "Первая линия");
        String clientToken = login(client.getEmail());
        String agentToken = login(agent.getEmail());
        long id = create(clientToken, "Повторный сбой почты", "После очистки квоты письма снова не доходят до ящика.");
        walkToResolved(agentToken, id);

        transition(clientToken, id, "{\"action\":\"REOPEN\",\"reason\":\"Проблема вернулась через час\"}")
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.ticket.reopenCount").value(1));
    }

    @Test
    @DisplayName("Клиент отменяет новое обращение с причиной")
    void cancel_fromNew_setsCancelled() throws Exception {
        var client = createUser(UserRole.CLIENT);
        String clientToken = login(client.getEmail());
        long id = create(clientToken, "Лишний запрос доступа", "Создала обращение по ошибке, доступ уже восстановили сами.");

        transition(clientToken, id, "{\"action\":\"CANCEL\",\"reason\":\"Вопрос снят\"}")
                .andExpect(jsonPath("$.ticket.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("Недопустимый переход возвращает 409")
    void illegalTransition_returns409() throws Exception {
        var client = createUser(UserRole.CLIENT);
        String clientToken = login(client.getEmail());
        long id = create(clientToken, "Ранний старт", "Обращение ещё не взято в работу, старт должен быть запрещён.");

        mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, auth(clientToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"START\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_TRANSITION"));
    }

    private long create(String token, String subject, String description) throws Exception {
        String body = mockMvc.perform(post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, auth(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"%s","description":"%s","categoryId":%d}
                                """.formatted(subject, description, categoryId("ACCESS"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.ticket.id")).longValue();
    }

    private org.springframework.test.web.servlet.ResultActions transition(String token, long id, String json) throws Exception {
        return mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, auth(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk());
    }

    private void comment(String token, long id, String body) throws Exception {
        mockMvc.perform(post("/api/v1/tickets/" + id + "/comments")
                        .header(HttpHeaders.AUTHORIZATION, auth(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"body":"%s","visibility":"PUBLIC"}
                                """.formatted(body)))
                .andExpect(status().isCreated());
    }

    private void walkToResolved(String agentToken, long id) throws Exception {
        mockMvc.perform(post("/api/v1/tickets/" + id + "/take").header(HttpHeaders.AUTHORIZATION, auth(agentToken))).andExpect(status().isOk());
        transition(agentToken, id, "{\"action\":\"%s\"}".formatted(TicketAction.START));
        transition(agentToken, id, "{\"action\":\"RESOLVE\",\"comment\":\"Повторно проверили доставку, очередь очищена.\"}");
    }

    private static String auth(String token) {
        return "Bearer " + token;
    }
}
