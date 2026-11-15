package by.ticketflow.ticket.assistant;

import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.common.domain.ArticleStatus;
import by.ticketflow.ticket.common.domain.CommentSource;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.knowledge.domain.KnowledgeArticle;
import by.ticketflow.ticket.support.AssistantTestSupport;
import by.ticketflow.ticket.ticket.domain.TicketComment;
import by.ticketflow.ticket.ticket.infrastructure.TicketCommentRepository;
import by.ticketflow.ticket.user.domain.UserAccount;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.notContaining;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReplyDraftIT extends AssistantTestSupport {

    private static final String DRAFT = "Здравствуйте!\nОткройте профиль и нажмите «Подключить».";

    @Autowired
    private TicketCommentRepository commentRepository;

    @Test
    @DisplayName("Черновик запрашивает только сотрудник с доступом к обращению")
    void replyDraft_rbac() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount foreignAgent = createUser(UserRole.AGENT);
        join(foreignAgent, newScope().group().getName());
        long id = createTicket(login(client.getEmail()), "Вопрос по настройке", "Не получается настроить рабочее место.", scope.categoryId());

        draft(login(client.getEmail()), id).andExpect(status().isForbidden());
        draft(login(foreignAgent.getEmail()), id).andExpect(status().isForbidden());
        draft(login(createUser(UserRole.ADMIN).getEmail()), id).andExpect(status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/tickets/" + id + "/ai/reply-draft")).andExpect(status().isUnauthorized());
        assertThat(AI.getAllServeEvents()).isEmpty();
    }

    @Test
    @DisplayName("Черновик: в ИИ уходят публичная переписка и статьи категории; отправка без правок → ACCEPTED, источник AI_DRAFT")
    void replyDraft_sentUnchanged_isAccepted() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount agent = createUser(UserRole.AGENT);
        UserAccount author = createUser(UserRole.SUPERVISOR);
        join(agent, scope.group().getName());
        String word = uniqueWord();
        KnowledgeArticle inCategory = article(author, "Как подключить " + word,
                "Чтобы подключить " + word + ", откройте профиль.", ArticleStatus.PUBLISHED, scope.categoryId());
        article(author, "Другая категория про " + word, "Тоже про " + word + ".", ArticleStatus.PUBLISHED, categoryId("BILLING"));
        String clientToken = login(client.getEmail());
        String agentToken = login(agent.getEmail());
        long id = createTicket(clientToken, "Не подключается " + word, "Помогите подключить " + word + " на ноутбуке.", scope.categoryId());
        comment(clientToken, id, "Пробовал перезагрузить, не помогло.", "PUBLIC", null).andExpect(status().isCreated());
        comment(agentToken, id, "Внутренняя заметка: похоже на сбой профиля.", "INTERNAL", null).andExpect(status().isCreated());
        comment(agentToken, id, "Какая версия клиента установлена?", "PUBLIC", null).andExpect(status().isCreated());
        AI.stubFor(post(urlEqualTo(REPLY_DRAFT)).willReturn(draftResponse(DRAFT, inCategory.getId())));

        String body = draft(agentToken, id)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("REPLY_DRAFT"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.ticketId").value(id))
                .andExpect(jsonPath("$.generatedText").value(DRAFT))
                .andExpect(jsonPath("$.provider").value("mock"))
                .andExpect(jsonPath("$.articles.length()").value(1))
                .andExpect(jsonPath("$.articles[0].id").value(inCategory.getId()))
                .andExpect(jsonPath("$.articles[0].title").value("Как подключить " + word))
                .andReturn().getResponse().getContentAsString();
        long draftId = ((Number) JsonPath.read(body, "$.id")).longValue();

        AI.verify(postRequestedFor(urlEqualTo(REPLY_DRAFT))
                .withHeader("X-Internal-Api-Key", equalTo("test-internal-key"))
                .withRequestBody(matchingJsonPath("$.ticketId", equalTo(Long.toString(id))))
                .withRequestBody(matchingJsonPath("$.subject", equalTo("Не подключается " + word)))
                .withRequestBody(matchingJsonPath("$.conversation.length()", equalTo("2")))
                .withRequestBody(matchingJsonPath("$.conversation[0].authorRole", equalTo("CLIENT")))
                .withRequestBody(matchingJsonPath("$.conversation[0].text", equalTo("Пробовал перезагрузить, не помогло.")))
                .withRequestBody(matchingJsonPath("$.conversation[1].authorRole", equalTo("AGENT")))
                .withRequestBody(matchingJsonPath("$.articles.length()", equalTo("1")))
                .withRequestBody(matchingJsonPath("$.articles[0].id", equalTo(Long.toString(inCategory.getId()))))
                .withRequestBody(notContaining("Внутренняя заметка")));

        // Переводы строк из textarea браузера (CRLF) правкой не считаются.
        comment(agentToken, id, DRAFT.replace("\n", "\\r\\n"), "PUBLIC", draftId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("AI_DRAFT"));

        AiSuggestion used = suggestionRepository.findById(draftId).orElseThrow();
        assertThat(used.getType()).isEqualTo(AiSuggestionType.REPLY_DRAFT);
        assertThat(used.getStatus()).isEqualTo(AiSuggestionStatus.ACCEPTED);
        assertThat(used.getDecidedBy()).isEqualTo(agent.getId());
        assertThat(used.getRequestedBy()).isEqualTo(agent.getId());
        assertThat(used.getLatencyMs()).isEqualTo(950);
        List<TicketComment> comments = commentRepository.findByTicketIdOrderByCreatedAtAsc(id);
        assertThat(comments).filteredOn(item -> item.getSource() == CommentSource.AI_DRAFT)
                .singleElement()
                .satisfies(item -> assertThat(item.getAiSuggestionId()).isEqualTo(draftId));
        assertThat(ticket(id).getFirstRespondedAt()).isNotNull();

        // Использованный черновик второй раз не отправить.
        comment(agentToken, id, DRAFT, "PUBLIC", draftId).andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("Отправка черновика с правками → MODIFIED; внутренним комментарием и к чужому обращению — нельзя")
    void replyDraft_sentEdited_isModified() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount agent = createUser(UserRole.AGENT);
        join(agent, scope.group().getName());
        String clientToken = login(client.getEmail());
        String agentToken = login(agent.getEmail());
        long id = createTicket(clientToken, "Вопрос про " + uniqueWord(), "Нужна помощь с настройкой рабочего места.", scope.categoryId());
        long other = createTicket(clientToken, "Другое обращение", "Совсем другой вопрос по другой теме.", scope.categoryId());
        AI.stubFor(post(urlEqualTo(REPLY_DRAFT)).willReturn(draftResponse(DRAFT, null)));
        long draftId = draftId(draft(agentToken, id));

        // Без статей по категории поиск идёт без фильтра; статей нет — список пуст.
        AI.verify(postRequestedFor(urlEqualTo(REPLY_DRAFT))
                .withRequestBody(matchingJsonPath("$.articles.length()", equalTo("0")))
                .withRequestBody(matchingJsonPath("$.conversation.length()", equalTo("0"))));

        comment(agentToken, id, DRAFT, "INTERNAL", draftId).andExpect(status().isUnprocessableEntity());
        comment(agentToken, other, DRAFT, "PUBLIC", draftId).andExpect(status().isNotFound());
        comment(clientToken, id, DRAFT, "PUBLIC", draftId).andExpect(status().isForbidden());
        assertThat(suggestionRepository.findById(draftId).orElseThrow().getStatus()).isEqualTo(AiSuggestionStatus.PENDING);
        assertThat(commentRepository.findByTicketIdOrderByCreatedAtAsc(id)).isEmpty();

        comment(agentToken, id, DRAFT + " Если не получится, напишите нам.", "PUBLIC", draftId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("AI_DRAFT"));

        assertThat(suggestionRepository.findById(draftId).orElseThrow().getStatus()).isEqualTo(AiSuggestionStatus.MODIFIED);
    }

    @Test
    @DisplayName("ИИ недоступен — 503 AI_UNAVAILABLE; закрытое обращение — 422")
    void replyDraft_unavailableAndFinalStatus() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount agent = createUser(UserRole.AGENT);
        join(agent, scope.group().getName());
        String clientToken = login(client.getEmail());
        String agentToken = login(agent.getEmail());
        long id = createTicket(clientToken, "Вопрос про " + uniqueWord(), "Нужна помощь с настройкой рабочего места.", scope.categoryId());
        AI.stubFor(post(urlEqualTo(REPLY_DRAFT)).willReturn(aResponse().withStatus(502)));

        draft(agentToken, id)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
        AI.verify(3, postRequestedFor(urlEqualTo(REPLY_DRAFT)));
        assertThat(suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id)).isEmpty();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/tickets/" + id + "/transitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"CANCEL\",\"reason\":\"Уже не актуально\"}"))
                .andExpect(status().isOk());
        draft(agentToken, id).andExpect(status().isUnprocessableEntity());
    }

    private ResultActions draft(String token, long ticketId) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/tickets/" + ticketId + "/ai/reply-draft")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static long draftId(ResultActions result) throws Exception {
        String body = result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions comment(String token, long ticketId, String text, String visibility, Long draftId) throws Exception {
        String json = "{\"body\":\"" + text.replace("\n", "\\n") + "\",\"visibility\":\"" + visibility + "\""
                + (draftId == null ? "" : ",\"aiSuggestionId\":" + draftId) + "}";
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/tickets/" + ticketId + "/comments")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder draftResponse(String text, Long articleId) {
        return aResponse().withHeader("Content-Type", "application/json").withBody("""
                {"text":"%s","usedArticleIds":[%s],"provider":"mock","model":"mock-keywords-v1",
                 "latencyMs":950,"promptTokens":null,"completionTokens":null}
                """.formatted(text.replace("\n", "\\n"), articleId == null ? "" : articleId.toString()));
    }
}
