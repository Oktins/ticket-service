package by.ticketflow.ticket.ticket;

import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import by.ticketflow.ticket.support.MutableClock;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TicketLifecycleIT extends IntegrationTestBase {

    @Test
    void fullPath_pauseShiftsSla_reopenCancelAndIllegalTransition() throws Exception {
        var client = createUser(UserRole.CLIENT);
        var agent = createUser(UserRole.AGENT);
        join(agent, "Первая линия");
        String clientToken = login(client.getEmail());
        String agentToken = login(agent.getEmail());
        long category = categoryId("ACCESS");

        String created = mockMvc.perform(post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"Не открывается почта","description":"С утра не приходят письма от коллег, проверьте ящик.","categoryId":%d}
                                """.formatted(category)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ticket.status").value("NEW"))
                .andExpect(jsonPath("$.ticket.number").exists())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(created, "$.ticket.id")).longValue();
        Instant dueBefore = Instant.parse(JsonPath.read(created, "$.ticket.resolutionDueAt"));

        mockMvc.perform(post("/api/v1/tickets/" + id + "/take").header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("ASSIGNED"));
        mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"START"}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"WAIT_CUSTOMER","comment":"Пришлите, пожалуйста, точный адрес ящика."}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("WAITING_CUSTOMER"));

        MutableClock.INSTANCE.plus(Duration.ofDays(3));
        clientToken = login(client.getEmail());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/comments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"body":"Адрес client@example.com, письма ждала вчера.","visibility":"PUBLIC"}
                                """))
                .andExpect(status().isCreated());

        String resumed = mockMvc.perform(get("/api/v1/tickets/" + id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.ticket.slaPausedAt").isEmpty())
                .andReturn().getResponse().getContentAsString();
        Instant dueAfter = Instant.parse(JsonPath.read(resumed, "$.ticket.resolutionDueAt"));
        assertThat(dueAfter).isAfter(dueBefore);

        agentToken = login(agent.getEmail());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"RESOLVE","comment":"Квота ящика очищена, письма снова доставляются."}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("RESOLVED"));
        mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"CLOSE"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("CLOSED"));

        String another = create(clientToken, category, "Повторный сбой почты", "После очистки квоты письма снова не доходят до ящика.");
        long reopenId = ((Number) JsonPath.read(another, "$.ticket.id")).longValue();
        agentToken = login(agent.getEmail());
        walkToResolved(agentToken, reopenId);
        clientToken = login(client.getEmail());
        mockMvc.perform(post("/api/v1/tickets/" + reopenId + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"REOPEN","reason":"Проблема вернулась через час"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.ticket.reopenCount").value(1));

        String cancelBody = create(clientToken, category, "Лишний запрос доступа", "Создала обращение по ошибке, доступ уже восстановили.");
        long cancelId = ((Number) JsonPath.read(cancelBody, "$.ticket.id")).longValue();
        mockMvc.perform(post("/api/v1/tickets/" + cancelId + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"CANCEL","reason":"Вопрос снят"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/tickets/" + cancelId + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"START"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_TRANSITION"));
    }

    private String create(String token, long category, String subject, String description) throws Exception {
        return mockMvc.perform(post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"%s","description":"%s","categoryId":%d}
                                """.formatted(subject, description, category)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    private void walkToResolved(String agentToken, long id) throws Exception {
        mockMvc.perform(post("/api/v1/tickets/" + id + "/take").header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"%s\"}".formatted(TicketAction.START)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"RESOLVE","comment":"Повторно проверили доставку, очередь очищена."}
                                """))
                .andExpect(status().isOk());
    }
}
