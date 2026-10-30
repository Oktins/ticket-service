package by.ticketflow.ticket.admin;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.support.IntegrationTestBase;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GroupMembersIT extends IntegrationTestBase {

    @Test
    @DisplayName("Активных агентов группы видят руководитель и администратор")
    void activeAgents_supervisorAndAdmin_ok_agentAndClientForbidden() throws Exception {
        var agent = createUser(UserRole.AGENT);
        var blocked = createUser(UserRole.AGENT);
        var supervisorMember = createUser(UserRole.SUPERVISOR);
        var supervisor = createUser(UserRole.SUPERVISOR);
        var admin = createUser(UserRole.ADMIN);
        var client = createUser(UserRole.CLIENT);
        var outsider = createUser(UserRole.AGENT);
        join(agent, "Первая линия");
        join(blocked, "Первая линия");
        join(supervisorMember, "Первая линия");
        blocked.setStatus(UserStatus.BLOCKED);
        userRepository.save(blocked);
        long groupId = groupRepository.findByName("Первая линия").orElseThrow().getId();

        mockMvc.perform(get("/api/v1/support-groups/" + groupId + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(supervisor.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId==" + agent.getId() + ")].role", Matchers.hasItem("AGENT")))
                .andExpect(jsonPath("$[?(@.userId==" + blocked.getId() + ")]").isEmpty())
                .andExpect(jsonPath("$[?(@.userId==" + supervisorMember.getId() + ")]").isEmpty());

        mockMvc.perform(get("/api/v1/support-groups/" + groupId + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(admin.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId==" + agent.getId() + ")]").isNotEmpty());

        mockMvc.perform(get("/api/v1/support-groups/" + groupId + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(outsider.getEmail())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/support-groups/" + groupId + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(client.getEmail())))
                .andExpect(status().isForbidden());
    }
}
