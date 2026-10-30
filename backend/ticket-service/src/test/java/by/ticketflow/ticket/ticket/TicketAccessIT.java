package by.ticketflow.ticket.ticket;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TicketAccessIT extends IntegrationTestBase {

    @Test
    void foreignClientGets404_foreignAgentGets403_internalHiddenFromClient() throws Exception {
        var owner = createUser(UserRole.CLIENT);
        var stranger = createUser(UserRole.CLIENT);
        var insider = createUser(UserRole.AGENT);
        var outsider = createUser(UserRole.AGENT);
        join(insider, "Первая линия");
        join(outsider, "Биллинг");
        String ownerToken = login(owner.getEmail());
        String strangerToken = login(stranger.getEmail());
        String insiderToken = login(insider.getEmail());
        String outsiderToken = login(outsider.getEmail());

        String body = mockMvc.perform(post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"Сброс пароля портала","description":"Не получается войти после трёх попыток, прошу сбросить пароль.","categoryId":%d}
                                """.formatted(categoryId("ACCESS"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.ticket.id")).longValue();

        mockMvc.perform(get("/api/v1/tickets/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/tickets/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/tickets/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + insiderToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/tickets/" + id + "/take").header(HttpHeaders.AUTHORIZATION, "Bearer " + insiderToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/comments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + insiderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"body":"Служебная заметка: похоже на блокировку после неудачных входов.","visibility":"INTERNAL"}
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/tickets/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comments[?(@.visibility=='INTERNAL')]").isEmpty());
        mockMvc.perform(get("/api/v1/tickets/" + id + "/comments").header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.visibility=='INTERNAL')]").isEmpty());
    }
}
