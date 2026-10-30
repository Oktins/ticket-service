package by.ticketflow.ticket.ticket;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import by.ticketflow.ticket.support.MutableClock;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.time.Duration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TicketQueryIT extends IntegrationTestBase {

    @Test
    void filtersScopePaginationAndForbiddenSort() throws Exception {
        var client = createUser(UserRole.CLIENT);
        var other = createUser(UserRole.CLIENT);
        var agent = createUser(UserRole.AGENT);
        join(agent, "Первая линия");
        String clientToken = login(client.getEmail());
        String otherToken = login(other.getEmail());
        String agentToken = login(agent.getEmail());
        long access = categoryId("ACCESS");
        long billing = categoryId("BILLING");

        create(clientToken, access, "Первое обращение клиента", "Нужен доступ к общей папке отдела продаж, сейчас отказ.");
        MutableClock.INSTANCE.plus(Duration.ofMinutes(1));
        String second = create(clientToken, access, "Второе обращение клиента", "Папка по-прежнему недоступна после повторного входа в систему.");
        mockMvc.perform(post("/api/v1/tickets/" + jsonId(second) + "/take")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken))
                .andExpect(status().isOk());
        create(otherToken, billing, "Счёт другого клиента", "Прошу прислать счёт за прошлый месяц и акт сверки.");

        mockMvc.perform(get("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .param("status", "NEW")
                        .param("q", "Первое"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].subject").value("Первое обращение клиента"));

        mockMvc.perform(get("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .param("scope", "unassigned"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.subject=='Первое обращение клиента')]").isNotEmpty())
                .andExpect(jsonPath("$.content[?(@.subject=='Второе обращение клиента')]").isEmpty());

        mockMvc.perform(get("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .param("scope", "mine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.subject=='Второе обращение клиента')]").isNotEmpty())
                .andExpect(jsonPath("$.content[?(@.subject=='Счёт другого клиента')]").isEmpty());

        mockMvc.perform(get("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .param("scope", "all"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .param("page", "0")
                        .param("size", "1")
                        .param("sort", "createdAt,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .param("sort", "description,desc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void sortByPriorityDesc_putsCriticalFirst() throws Exception {
        var client = createUser(UserRole.CLIENT);
        var agent = createUser(UserRole.AGENT);
        join(agent, "Первая линия");
        String clientToken = login(client.getEmail());
        String agentToken = login(agent.getEmail());
        long access = categoryId("ACCESS");
        create(clientToken, access, "Обычное обращение", "Нужна консультация по настройке почтового клиента на ноутбуке.");
        String critical = create(clientToken, access, "Аварийное обращение", "Портал недоступен у всего отдела с самого утра.");
        long criticalId = jsonId(critical);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/tickets/" + criticalId + "/classification")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"priority":"CRITICAL","reason":"Массовый сбой"}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .param("sort", "priority,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].priority").value("CRITICAL"));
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

    private static long jsonId(String body) {
        return ((Number) com.jayway.jsonpath.JsonPath.read(body, "$.ticket.id")).longValue();
    }
}
