package by.ticketflow.ticket.admin;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CatalogAdminIT extends IntegrationTestBase {

    @Test
    @DisplayName("Вес ключевого слова вне 1..5 отклоняется")
    void keywords_weightOutOfRange_returns400() throws Exception {
        String admin = login(createUser(UserRole.ADMIN).getEmail());
        mockMvc.perform(put("/api/v1/admin/categories/" + categoryId("GENERAL") + "/keywords")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"keywords":[{"keyword":"тест","weight":6}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Категория с обращениями деактивируется, а не удаляется")
    void deleteCategory_withTickets_deactivates() throws Exception {
        var client = createUser(UserRole.CLIENT);
        var admin = createUser(UserRole.ADMIN);
        String clientToken = login(client.getEmail());
        String adminToken = login(admin.getEmail());
        long category = categoryId("GENERAL");
        mockMvc.perform(post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"Вопрос по категории","description":"Нужна консультация, чтобы категория оказалась занятой обращением.","categoryId":%d}
                                """.formatted(category)))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/v1/admin/categories/" + category)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("В группу можно добавить только агента или руководителя")
    void addMember_clientRejected_agentAccepted() throws Exception {
        var admin = createUser(UserRole.ADMIN);
        var client = createUser(UserRole.CLIENT);
        var agent = createUser(UserRole.AGENT);
        String token = login(admin.getEmail());
        long groupId = groupRepository.findByName("Первая линия").orElseThrow().getId();

        mockMvc.perform(put("/api/v1/admin/support-groups/" + groupId + "/members/" + client.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnprocessableContent());
        mockMvc.perform(put("/api/v1/admin/support-groups/" + groupId + "/members/" + agent.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/admin/support-groups/" + groupId + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId==" + agent.getId() + ")].role", Matchers.hasItem("AGENT")));
    }

    @Test
    void groupAdminCanManageTelegramChatAndDeleteUnusedGroup() throws Exception {
        String token = "Bearer " + login(createUser(UserRole.ADMIN).getEmail());
        String base = "/api/v1/admin/support-groups";
        String response = mockMvc.perform(post(base).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Группа Telegram","description":"Демо интеграции",
                                 "telegramChatId":" -10012345 ","active":true}
                                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.telegramChatId").value("-10012345"))
                .andReturn().getResponse().getContentAsString();
        String path = base + "/" + com.jayway.jsonpath.JsonPath.read(response, "$.id");
        mockMvc.perform(get(path).header("Authorization", token)).andExpect(status().isOk());
        mockMvc.perform(put(path).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Обновлённая группа Telegram","telegramChatId":"-10054321","active":true}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.telegramChatId").value("-10054321"));
        mockMvc.perform(get(base).header("Authorization", token)).andExpect(status().isOk());
        mockMvc.perform(delete(path).header("Authorization", token)).andExpect(status().isNoContent());
        mockMvc.perform(get(path).header("Authorization", token)).andExpect(status().isNotFound());
    }
}
