package by.ticketflow.ai;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.notContaining;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Синхронный REST ИИ-сервиса: ключ, маскирование ПДн, оба вида запросов. LLM заменён WireMock.
 */
@SpringBootTest(properties = {"spring.kafka.listener.auto-startup=false", "spring.kafka.admin.auto-create=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssistRestIT {

    private static final WireMockServer LLM = new WireMockServer(WireMockConfiguration.options().dynamicPort());
    private static final String COMPLETIONS = "/v1/chat/completions";
    private static final String KEY = "test-internal-key";

    static {
        LLM.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("ticketflow.ai.provider", () -> "openrouter");
        registry.add("ticketflow.ai.internal-api-key", () -> KEY);
        registry.add("ticketflow.ai.llm.base-url", () -> LLM.baseUrl() + "/v1");
        registry.add("ticketflow.ai.llm.api-key", () -> "test-llm-key");
        registry.add("ticketflow.ai.llm.retry-backoff", () -> "20ms");
    }

    @AfterAll
    static void stopLlm() {
        LLM.stop();
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MeterRegistry meters;

    @BeforeEach
    void resetLlm() {
        LLM.resetAll();
    }

    @Test
    @DisplayName("Без ключа и с неверным ключом — 401; health открыт")
    void internalApi_requiresKey() throws Exception {
        String body = "{\"question\":\"Как сбросить пароль?\",\"articles\":[]}";

        mockMvc.perform(internal("/internal/v1/ai/self-service", body, null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(internal("/internal/v1/ai/self-service", body, "wrong-key"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(internal("/internal/v1/ai/reply-draft", "{}", null))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        assertThat(LLM.getAllServeEvents()).isEmpty();
    }

    @Test
    @DisplayName("Черновик ответа: текст, использованные статьи, токены; ПДн в запросе к модели замаскированы")
    void replyDraft_masksPersonalData() throws Exception {
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).willReturn(completion(
                "{\\\"text\\\":\\\"Здравствуйте! Проверьте профиль VPN.\\\",\\\"usedArticleIds\\\":[16,404]}", 210, 40)));

        mockMvc.perform(internal("/internal/v1/ai/reply-draft", """
                        {"ticketId":7,"subject":"Не работает VPN у ivanov@example.by",
                         "description":"Позвоните на +375 29 111-22-33, не подключается VPN.",
                         "conversation":[{"authorRole":"CLIENT","text":"Мой второй адрес petrov@example.by"},
                                         {"authorRole":"AGENT","text":"Какая ошибка на экране?"}],
                         "articles":[{"id":16,"title":"Настройка VPN","excerpt":"Клиент VPN ставится из каталога."}]}
                        """, KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Здравствуйте! Проверьте профиль VPN."))
                .andExpect(jsonPath("$.usedArticleIds.length()").value(1))
                .andExpect(jsonPath("$.usedArticleIds[0]").value(16))
                .andExpect(jsonPath("$.provider").value("openrouter"))
                .andExpect(jsonPath("$.model").value("test/model-2026"))
                .andExpect(jsonPath("$.promptTokens").value(210))
                .andExpect(jsonPath("$.completionTokens").value(40))
                .andExpect(jsonPath("$.latencyMs").isNumber());

        LLM.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
                .withRequestBody(notContaining("ivanov@example.by"))
                .withRequestBody(notContaining("petrov@example.by"))
                .withRequestBody(notContaining("111-22-33"))
                .withRequestBody(containing("[EMAIL]"))
                .withRequestBody(containing("[PHONE]"))
                .withRequestBody(containing("Настройка VPN"))
                .withRequestBody(containing("Какая ошибка на экране?")));
        assertThat(meters.get("ai.requests").tag("type", "REPLY_DRAFT").tag("status", "SUCCESS").counter().count())
                .isGreaterThanOrEqualTo(1.0);
    }

    @Test
    @DisplayName("Самообслуживание: ответ по статьям; ПДн из вопроса замаскированы")
    void selfService_answersFromArticles() throws Exception {
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).willReturn(completion(
                "{\\\"answer\\\":\\\"Нажмите «Забыли пароль» на странице входа.\\\",\\\"confidence\\\":0.9,"
                        + "\\\"suggestCreateTicket\\\":false,\\\"usedArticleIds\\\":[15]}", 150, 25)));

        mockMvc.perform(internal("/internal/v1/ai/self-service", """
                        {"question":"Забыл пароль, моя почта sidorov@example.by",
                         "articles":[{"id":15,"title":"Сброс пароля","excerpt":"Ссылка «Забыли пароль»."}]}
                        """, KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Нажмите «Забыли пароль» на странице входа."))
                .andExpect(jsonPath("$.confidence").value(0.9))
                .andExpect(jsonPath("$.suggestCreateTicket").value(false))
                .andExpect(jsonPath("$.usedArticleIds[0]").value(15))
                .andExpect(jsonPath("$.provider").value("openrouter"));

        LLM.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
                .withRequestBody(notContaining("sidorov@example.by"))
                .withRequestBody(containing("[EMAIL]")));
    }

    @Test
    @DisplayName("Самообслуживание без статей: suggestCreateTicket без обращения к модели")
    void selfService_withoutArticles_suggestsTicket() throws Exception {
        mockMvc.perform(internal("/internal/v1/ai/self-service",
                        "{\"question\":\"Как заказать пропуск для гостя?\",\"articles\":[]}", KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestCreateTicket").value(true))
                .andExpect(jsonPath("$.answer").value("В базе знаний нет ответа на этот вопрос. Рекомендуем создать обращение."))
                .andExpect(jsonPath("$.usedArticleIds.length()").value(0))
                .andExpect(jsonPath("$.provider").value("rules"));

        assertThat(LLM.getAllServeEvents()).isEmpty();
    }

    @Test
    @DisplayName("Модель дважды вернула мусор или недоступна — 503 AI_UNAVAILABLE; пустой запрос — 400")
    void failures_areReported() throws Exception {
        String body = """
                {"question":"Как сбросить пароль?","articles":[{"id":15,"title":"Сброс пароля","excerpt":"…"}]}""";
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).willReturn(completion("Не знаю.", 10, 2)));
        mockMvc.perform(internal("/internal/v1/ai/self-service", body, KEY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
        LLM.verify(2, postRequestedFor(urlEqualTo(COMPLETIONS)));

        LLM.resetAll();
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).willReturn(aResponse().withStatus(500)));
        mockMvc.perform(internal("/internal/v1/ai/self-service", body, KEY))
                .andExpect(status().isServiceUnavailable());
        LLM.verify(3, postRequestedFor(urlEqualTo(COMPLETIONS)));

        mockMvc.perform(internal("/internal/v1/ai/self-service", "{\"question\":\" \"}", KEY))
                .andExpect(status().isBadRequest());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder internal(
            String path, String body, String key) {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        return key == null ? request : request.header("X-Internal-Api-Key", key);
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder completion(
            String escapedContent, int promptTokens, int completionTokens) {
        return aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody("""
                        {"id":"gen-1","model":"test/model-2026",
                         "choices":[{"index":0,"message":{"role":"assistant","content":"%s"},"finish_reason":"stop"}],
                         "usage":{"prompt_tokens":%d,"completion_tokens":%d,"total_tokens":%d}}
                        """.formatted(escapedContent, promptTokens, completionTokens, promptTokens + completionTokens));
    }
}
