package by.ticketflow.ticket.admin;

import by.ticketflow.ticket.admin.application.UserAdminService;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.security.CurrentUser;
import by.ticketflow.ticket.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserAdminIT extends IntegrationTestBase {

    @Autowired
    private UserAdminService userAdminService;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("Блокировка отзывает refresh и сразу отклоняет access-токен")
    void block_revokesRefreshAndRejectsAccessToken() throws Exception {
        var admin = createUser(UserRole.ADMIN);
        var client = createUser(UserRole.CLIENT);
        var login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(client.getEmail(), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        String access = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        Cookie cookie = login.getResponse().getCookie("refresh_token");
        String adminToken = login(admin.getEmail());

        mockMvc.perform(post("/api/v1/admin/users/" + client.getId() + "/block")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(cookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Нельзя заблокировать себя")
    void block_self_isRejected() throws Exception {
        var admin = createUser(UserRole.ADMIN);
        var other = createUser(UserRole.ADMIN);
        String token = login(admin.getEmail());

        mockMvc.perform(post("/api/v1/admin/users/" + admin.getId() + "/block")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("свою")));
        org.assertj.core.api.Assertions.assertThat(other.getId()).isNotNull();
    }

    @Test
    @DisplayName("Нельзя заблокировать последнего активного администратора")
    void block_lastActiveAdmin_isRejected() {
        var actor = createUser(UserRole.ADMIN);
        var last = createUser(UserRole.ADMIN);
        jdbc.update("""
                UPDATE users
                   SET status = 'BLOCKED'
                 WHERE role_id = (SELECT id FROM roles WHERE code = 'ADMIN')
                   AND id <> ?
                """, last.getId());
        CurrentUser current = new CurrentUser(actor.getId(), actor.getEmail(), UserRole.ADMIN);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                current, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        try {
            assertThatThrownBy(() -> userAdminService.block(last.getId()))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("последнего");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("Роль клиента не меняется обновлением сотрудника")
    void update_clientRole_isRejected() throws Exception {
        var admin = createUser(UserRole.ADMIN);
        var client = createUser(UserRole.CLIENT);
        String token = login(admin.getEmail());

        mockMvc.perform(patch("/api/v1/admin/users/" + client.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Новое имя клиента","role":"AGENT"}
                                """))
                .andExpect(status().isUnprocessableContent());
    }
}
