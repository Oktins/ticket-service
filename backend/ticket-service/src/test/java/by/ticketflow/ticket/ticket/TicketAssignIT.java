package by.ticketflow.ticket.ticket;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TicketAssignIT extends IntegrationTestBase {

    @Test
    @DisplayName("Руководитель переназначает обращение в работе, не меняя статус")
    void supervisor_reassignsInProgressTicket_keepsStatus() throws Exception {
        var client = createUser(UserRole.CLIENT);
        var first = createUser(UserRole.AGENT);
        var second = createUser(UserRole.AGENT);
        var outsider = createUser(UserRole.AGENT);
        var supervisor = createUser(UserRole.SUPERVISOR);
        join(first, "Первая линия");
        join(second, "Первая линия");
        join(outsider, "Биллинг");
        join(supervisor, "Первая линия");
        String clientToken = login(client.getEmail());
        String firstToken = login(first.getEmail());
        String supervisorToken = login(supervisor.getEmail());
        String body = mockMvc.perform(post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"Доступ к папке проекта","description":"Нет прав на общую папку проекта, коллеги её видят.","categoryId":%d}
                                """.formatted(categoryId("ACCESS"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.ticket.id")).longValue();
        mockMvc.perform(post("/api/v1/tickets/" + id + "/take").header(HttpHeaders.AUTHORIZATION, "Bearer " + firstToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + firstToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"START\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/tickets/" + id + "/assign")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":%d}".formatted(second.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.ticket.assigneeId").value(second.getId()));
        mockMvc.perform(get("/api/v1/tickets/" + id + "/history").header(HttpHeaders.AUTHORIZATION, "Bearer " + supervisorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.eventType=='ASSIGNED')].oldValue", Matchers.hasItem(String.valueOf(first.getId()))))
                .andExpect(jsonPath("$[?(@.eventType=='ASSIGNED')].newValue", Matchers.hasItem(String.valueOf(second.getId()))));

        mockMvc.perform(post("/api/v1/tickets/" + id + "/assign")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":%d}".formatted(outsider.getId())))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/assign")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + firstToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":%d}".formatted(second.getId())))
                .andExpect(status().isForbidden());
    }
}
