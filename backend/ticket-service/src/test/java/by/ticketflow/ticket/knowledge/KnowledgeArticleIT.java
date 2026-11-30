package by.ticketflow.ticket.knowledge;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class KnowledgeArticleIT extends IntegrationTestBase {

    @Test
    void draftVisibilityFollowsRoleAndOnlySupervisorPublishes() throws Exception {
        String agent = token(UserRole.AGENT);
        String otherAgent = token(UserRole.AGENT);
        String client = token(UserRole.CLIENT);
        String supervisor = token(UserRole.SUPERVISOR);
        String body = """
                {"title":"Проверка квантового шлюза", "content":"Перезапустите шлюз и проверьте настройки локального доступа."}
                """;
        String result = mockMvc.perform(post("/api/v1/kb/articles").header("Authorization", agent)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(result, "$.id");
        String path = "/api/v1/kb/articles/" + id;
        mockMvc.perform(get(path).header("Authorization", client)).andExpect(status().isNotFound());
        mockMvc.perform(get(path).header("Authorization", otherAgent)).andExpect(status().isNotFound());
        mockMvc.perform(get(path).header("Authorization", agent)).andExpect(status().isOk());
        mockMvc.perform(post(path + "/publish").header("Authorization", agent)).andExpect(status().isForbidden());
        mockMvc.perform(put(path).header("Authorization", agent)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        mockMvc.perform(post(path + "/publish").header("Authorization", supervisor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.publishedAt").isNotEmpty());
        mockMvc.perform(put(path).header("Authorization", agent)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/kb/articles").param("q", "квантовый шлюз").param("status", "DRAFT")
                        .header("Authorization", client))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(id));
        mockMvc.perform(post(path + "/publish").header("Authorization", supervisor)).andExpect(status().isConflict());
        mockMvc.perform(post(path + "/archive").header("Authorization", supervisor)).andExpect(status().isOk());
        mockMvc.perform(get(path).header("Authorization", client)).andExpect(status().isNotFound());
    }

    private String token(UserRole role) throws Exception {
        return "Bearer " + login(createUser(role).getEmail());
    }
}
