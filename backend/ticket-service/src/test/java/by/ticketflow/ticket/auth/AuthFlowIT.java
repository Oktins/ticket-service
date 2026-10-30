package by.ticketflow.ticket.auth;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthFlowIT extends IntegrationTestBase {

    @Test
    void registerLoginRefreshReuseAndLogout() throws Exception {
        String email = "client-" + UUID.randomUUID() + "@ticketflow.test";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","fullName":"Анна Клиент"}
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CLIENT"));

        MvcResult login = loginResult(email);
        String access = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        Cookie first = login.getResponse().getCookie("refresh_token");
        assert first != null;
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        MvcResult refreshed = mockMvc.perform(post("/api/v1/auth/refresh").cookie(first))
                .andExpect(status().isOk())
                .andReturn();
        Cookie second = refreshed.getResponse().getCookie("refresh_token");
        assert second != null;

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(first))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(second))
                .andExpect(status().isUnauthorized());

        MvcResult again = loginResult(email);
        Cookie live = again.getResponse().getCookie("refresh_token");
        String liveAccess = JsonPath.read(again.getResponse().getContentAsString(), "$.accessToken");
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + liveAccess)
                        .cookie(live))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(live))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void blockedUser_cannotLoginOrUseExistingToken() throws Exception {
        var user = createUser(UserRole.CLIENT);
        MvcResult login = loginResult(user.getEmail());
        String access = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        user.setStatus(UserStatus.BLOCKED);
        userRepository.save(user);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(user.getEmail(), PASSWORD)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_afterFiveFailures_returns429() throws Exception {
        var user = createUser(UserRole.CLIENT);
        String body = """
                {"email":"%s","password":"wrong-pass-1"}
                """.formatted(user.getEmail());
        for (int attempt = 0; attempt < 5; attempt++) {
            mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
    }

    @Test
    void logout_withoutAccessToken_revokesRefreshCookie() throws Exception {
        var user = createUser(UserRole.CLIENT);
        MvcResult login = loginResult(user.getEmail());
        Cookie cookie = login.getResponse().getCookie("refresh_token");

        mockMvc.perform(post("/api/v1/auth/logout").cookie(cookie))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(cookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refresh_twoConcurrentCalls_onlyOneSucceeds() throws Exception {
        var user = createUser(UserRole.CLIENT);
        Cookie cookie = loginResult(user.getEmail()).getResponse().getCookie("refresh_token");
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger unauthorized = new AtomicInteger();
        Runnable call = () -> {
            try {
                start.await();
                int status = mockMvc.perform(post("/api/v1/auth/refresh").cookie(cookie))
                        .andReturn().getResponse().getStatus();
                if (status == 200) {
                    ok.incrementAndGet();
                } else if (status == 401) {
                    unauthorized.incrementAndGet();
                }
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            } finally {
                done.countDown();
            }
        };
        Thread first = new Thread(call);
        Thread second = new Thread(call);
        first.start();
        second.start();
        start.countDown();
        org.assertj.core.api.Assertions.assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
        org.assertj.core.api.Assertions.assertThat(ok.get()).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(unauthorized.get()).isEqualTo(1);
    }

    private MvcResult loginResult(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
    }
}
