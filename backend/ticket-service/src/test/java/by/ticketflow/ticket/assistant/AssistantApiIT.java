package by.ticketflow.ticket.assistant;

import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.common.domain.ArticleStatus;
import by.ticketflow.ticket.common.domain.TicketChannel;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.knowledge.domain.KnowledgeArticle;
import by.ticketflow.ticket.support.AssistantTestSupport;
import by.ticketflow.ticket.user.domain.UserAccount;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssistantApiIT extends AssistantTestSupport {

    @Test
    @DisplayName("Вопрос со статьями: ответ ИИ, статьи и запись SELF_SERVICE")
    void ask_withArticles_returnsAnswerAndSavesSuggestion() throws Exception {
        UserAccount author = createUser(UserRole.SUPERVISOR);
        UserAccount client = createUser(UserRole.CLIENT);
        String word = uniqueWord();
        KnowledgeArticle article = article(author, "Как настроить " + word,
                "Чтобы настроить " + word + ", откройте профиль и нажмите «Подключить».", ArticleStatus.PUBLISHED, null);
        AI.stubFor(post(urlEqualTo(SELF_SERVICE)).willReturn(json("""
                {"answer":"Откройте профиль и нажмите «Подключить».","confidence":0.87,"suggestCreateTicket":false,
                 "usedArticleIds":[%d],"provider":"mock","model":"mock-keywords-v1","latencyMs":412}
                """.formatted(article.getId()))));
        String question = "Подскажите, как настроить " + word + " на рабочем месте?";

        String body = ask(login(client.getEmail()), question)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Откройте профиль и нажмите «Подключить»."))
                .andExpect(jsonPath("$.suggestCreateTicket").value(false))
                .andExpect(jsonPath("$.articles.length()").value(1))
                .andExpect(jsonPath("$.articles[0].id").value(article.getId()))
                .andExpect(jsonPath("$.articles[0].title").value("Как настроить " + word))
                .andReturn().getResponse().getContentAsString();
        String excerpt = JsonPath.read(body, "$.articles[0].excerpt");
        assertThat(excerpt).contains("«" + word + "»");

        long suggestionId = ((Number) JsonPath.read(body, "$.suggestionId")).longValue();
        AiSuggestion saved = suggestionRepository.findById(suggestionId).orElseThrow();
        assertThat(saved.getType()).isEqualTo(AiSuggestionType.SELF_SERVICE);
        assertThat(saved.getStatus()).isEqualTo(AiSuggestionStatus.PENDING);
        assertThat(saved.getTicket()).isNull();
        assertThat(saved.getRequestedBy()).isEqualTo(client.getId());
        assertThat(saved.getQuestion()).isEqualTo(question);
        assertThat(saved.getGeneratedText()).isEqualTo("Откройте профиль и нажмите «Подключить».");
        assertThat(saved.getConfidence()).isEqualByComparingTo("0.870");
        assertThat(saved.getProvider()).isEqualTo("mock");
        assertThat(saved.getModel()).isEqualTo("mock-keywords-v1");
        assertThat(saved.getLatencyMs()).isEqualTo(412);
        assertThat(saved.getHelpful()).isNull();

        AI.verify(postRequestedFor(urlEqualTo(SELF_SERVICE))
                .withHeader("X-Internal-Api-Key", equalTo("test-internal-key"))
                .withRequestBody(matchingJsonPath("$.question", equalTo(question)))
                .withRequestBody(matchingJsonPath("$.articles[0].title", containing(word))));
    }

    @Test
    @DisplayName("Вопрос без подходящих статей: ответ без вызова ИИ и совет создать обращение")
    void ask_withoutArticles_doesNotCallAi() throws Exception {
        UserAccount client = createUser(UserRole.CLIENT);

        String body = ask(login(client.getEmail()), "Где получить " + uniqueWord() + " для гостя офиса?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("В базе знаний нет ответа на этот вопрос. Рекомендуем создать обращение"))
                .andExpect(jsonPath("$.suggestCreateTicket").value(true))
                .andExpect(jsonPath("$.articles.length()").value(0))
                .andReturn().getResponse().getContentAsString();

        assertThat(AI.getAllServeEvents()).isEmpty();
        AiSuggestion saved = suggestionRepository
                .findById(((Number) JsonPath.read(body, "$.suggestionId")).longValue()).orElseThrow();
        assertThat(saved.getProvider()).isEqualTo("rules");
        assertThat(saved.getStatus()).isEqualTo(AiSuggestionStatus.PENDING);
    }

    @Test
    @DisplayName("Оценка ответа принимается один раз и только от автора вопроса")
    void feedback_onceAndOnlyByAuthor() throws Exception {
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount other = createUser(UserRole.CLIENT);
        String token = login(client.getEmail());
        long helpful = suggestionId(ask(token, "Где получить " + uniqueWord() + " для гостя офиса?"));
        long useless = suggestionId(ask(token, "Как заказать " + uniqueWord() + " в переговорную?"));

        feedback(login(other.getEmail()), helpful, true).andExpect(status().isNotFound());
        feedback(token, helpful, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.helpful").value(true));
        feedback(token, helpful, false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        feedback(token, useless, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        AiSuggestion accepted = suggestionRepository.findById(helpful).orElseThrow();
        assertThat(accepted.getHelpful()).isTrue();
        assertThat(accepted.getStatus()).isEqualTo(AiSuggestionStatus.ACCEPTED);
        assertThat(accepted.getDecidedBy()).isEqualTo(client.getId());
        assertThat(suggestionRepository.findById(useless).orElseThrow().getHelpful()).isFalse();
    }

    @Test
    @DisplayName("ИИ-сервис отвечает 500 после всех повторов — 503 AI_UNAVAILABLE, подсказка не сохраняется")
    void ask_aiReturns500_returns503() throws Exception {
        UserAccount author = createUser(UserRole.SUPERVISOR);
        UserAccount client = createUser(UserRole.CLIENT);
        String word = uniqueWord();
        article(author, "Про " + word, "Инструкция про " + word + ".", ArticleStatus.PUBLISHED, null);
        AI.stubFor(post(urlEqualTo(SELF_SERVICE)).willReturn(aResponse().withStatus(500)));
        long before = suggestionRepository.count();

        ask(login(client.getEmail()), "Расскажите, пожалуйста, про " + word)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"))
                .andExpect(jsonPath("$.detail").value("ИИ-ассистент недоступен, ответьте вручную"));

        AI.verify(3, postRequestedFor(urlEqualTo(SELF_SERVICE)));
        assertThat(suggestionRepository.count()).isEqualTo(before);
    }

    @Test
    @DisplayName("ИИ-сервис не отвечает за отведённое время — 503 AI_UNAVAILABLE")
    void ask_aiTimesOut_returns503() throws Exception {
        UserAccount author = createUser(UserRole.SUPERVISOR);
        UserAccount client = createUser(UserRole.CLIENT);
        String word = uniqueWord();
        article(author, "Про " + word, "Инструкция про " + word + ".", ArticleStatus.PUBLISHED, null);
        AI.stubFor(post(urlEqualTo(SELF_SERVICE)).willReturn(json("{}").withFixedDelay(3000)));

        ask(login(client.getEmail()), "Расскажите, пожалуйста, про " + word)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
    }

    @Test
    @DisplayName("Ошибка запроса к ИИ-сервису (401) не повторяется и даёт 503")
    void ask_aiRejectsKey_returns503WithoutRetry() throws Exception {
        UserAccount author = createUser(UserRole.SUPERVISOR);
        UserAccount client = createUser(UserRole.CLIENT);
        String word = uniqueWord();
        article(author, "Про " + word, "Инструкция про " + word + ".", ArticleStatus.PUBLISHED, null);
        AI.stubFor(post(urlEqualTo(SELF_SERVICE)).willReturn(aResponse().withStatus(401)));

        ask(login(client.getEmail()), "Расскажите, пожалуйста, про " + word)
                .andExpect(status().isServiceUnavailable());

        AI.verify(1, postRequestedFor(urlEqualTo(SELF_SERVICE)));
    }

    @Test
    @DisplayName("Обращение из ассистента: свой ответ → канал AI_ASSISTANT, чужой → 404")
    void createTicket_withAssistantSuggestion() throws Exception {
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount other = createUser(UserRole.CLIENT);
        String token = login(client.getEmail());
        long suggestionId = suggestionId(ask(token, "Где получить " + uniqueWord() + " для гостя офиса?"));
        String request = """
                {"subject":"Пропуск для гостя","description":"Где получить пропуск для гостя офиса?","assistantSuggestionId":%d}
                """.formatted(suggestionId);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(other.getEmail()))
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isNotFound());
        String body = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ticket.channel").value("AI_ASSISTANT"))
                .andReturn().getResponse().getContentAsString();

        long ticketId = ((Number) JsonPath.read(body, "$.ticket.id")).longValue();
        assertThat(ticket(ticketId).getChannel()).isEqualTo(TicketChannel.AI_ASSISTANT);
        long plain = createTicket(token, "Обычное обращение", "Создано без ассистента, канал портал.", null);
        assertThat(ticket(plain).getChannel()).isEqualTo(TicketChannel.PORTAL);
    }

    @Test
    @DisplayName("Ассистент доступен только клиенту; вопрос короче 10 символов — 400")
    void ask_rbacAndValidation() throws Exception {
        ask(login(createUser(UserRole.AGENT).getEmail()), "Как сбросить пароль от портала?")
                .andExpect(status().isForbidden());
        ask(login(createUser(UserRole.CLIENT).getEmail()), "Пароль?")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/assistant/ask")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Как сбросить пароль?\"}"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions ask(String token, String question) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/assistant/ask")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"" + question + "\"}"));
    }

    private ResultActions feedback(String token, long suggestionId, boolean helpful) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/assistant/answers/" + suggestionId + "/feedback")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"helpful\":" + helpful + "}"));
    }

    private static long suggestionId(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.suggestionId")).longValue();
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder json(String body) {
        return aResponse().withHeader("Content-Type", "application/json").withBody(body);
    }
}
