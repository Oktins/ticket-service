package by.ticketflow.ticket.assistant.application;

import by.ticketflow.contracts.ArticleRef;
import by.ticketflow.contracts.SelfServiceRequest;
import by.ticketflow.contracts.SelfServiceResponse;
import by.ticketflow.ticket.assistant.api.AssistantDtos.AnswerFeedbackResponse;
import by.ticketflow.ticket.assistant.api.AssistantDtos.ArticleResponse;
import by.ticketflow.ticket.assistant.api.AssistantDtos.AskResponse;
import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.assistant.infrastructure.AiSuggestionRepository;
import by.ticketflow.ticket.common.exception.ConflictException;
import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.common.security.SecurityUtils;
import by.ticketflow.ticket.knowledge.application.KnowledgeSearchService;
import by.ticketflow.ticket.knowledge.application.KnowledgeSearchService.FoundArticle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;

/**
 * Самообслуживание клиента (UC-02): ответ на вопрос по статьям базы знаний и оценка ответа.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantService {

    public static final int MAX_ARTICLES = 3;
    public static final String RULES_PROVIDER = "rules";
    public static final String NO_ARTICLES_ANSWER =
            "В базе знаний нет ответа на этот вопрос. Рекомендуем создать обращение";

    private final KnowledgeSearchService knowledge;
    private final AssistantClient client;
    private final AiSuggestionRepository suggestions;
    private final Clock clock;

    /**
     * Метод не транзакционный: обращение к ИИ-сервису может длиться десятки секунд,
     * соединение с БД на это время не удерживается.
     */
    public AskResponse ask(String rawQuestion) {
        Long userId = SecurityUtils.current().id();
        String question = rawQuestion.trim();
        List<FoundArticle> articles = knowledge.search(question, null, MAX_ARTICLES);

        AiSuggestion suggestion = new AiSuggestion();
        suggestion.setType(AiSuggestionType.SELF_SERVICE);
        suggestion.setStatus(AiSuggestionStatus.PENDING);
        suggestion.setRequestedBy(userId);
        suggestion.setQuestion(question);
        boolean suggestCreateTicket;
        if (articles.isEmpty()) {
            // Отвечать не по чему: ИИ не вызывается, чтобы он не выдумал ответ.
            suggestion.setGeneratedText(NO_ARTICLES_ANSWER);
            suggestion.setProvider(RULES_PROVIDER);
            suggestCreateTicket = true;
        } else {
            SelfServiceResponse response = client.selfService(new SelfServiceRequest(
                    question,
                    articles.stream().map(item -> new ArticleRef(item.id(), item.title(), item.excerpt())).toList()));
            suggestion.setGeneratedText(response.answer());
            suggestion.setConfidence(confidence(response.confidence()));
            suggestion.setProvider(response.provider());
            suggestion.setModel(response.model());
            suggestion.setLatencyMs(response.latencyMs() == null ? null : response.latencyMs().intValue());
            suggestCreateTicket = response.suggestCreateTicket();
        }
        suggestion.setCreatedAt(clock.instant());
        AiSuggestion saved = suggestions.save(suggestion);
        log.info("Assistant answered user {} with {} articles, suggestCreateTicket={}",
                userId, articles.size(), suggestCreateTicket);
        return new AskResponse(
                saved.getId(),
                saved.getGeneratedText(),
                articles.stream().map(item -> new ArticleResponse(item.id(), item.title(), item.excerpt())).toList(),
                suggestCreateTicket);
    }

    /** Оценку ставит автор вопроса и только один раз. */
    @Transactional
    public AnswerFeedbackResponse feedback(Long suggestionId, boolean helpful) {
        Long userId = SecurityUtils.current().id();
        AiSuggestion suggestion = suggestions
                .findByIdAndTypeAndRequestedBy(suggestionId, AiSuggestionType.SELF_SERVICE, userId)
                .orElseThrow(() -> new NotFoundException("Ответ ассистента не найден"));
        if (suggestion.getHelpful() != null || suggestion.getStatus() != AiSuggestionStatus.PENDING) {
            throw new ConflictException("Оценка этого ответа уже сохранена");
        }
        suggestion.setHelpful(helpful);
        suggestion.setStatus(helpful ? AiSuggestionStatus.ACCEPTED : AiSuggestionStatus.REJECTED);
        suggestion.setDecidedBy(userId);
        suggestion.setDecidedAt(clock.instant());
        return new AnswerFeedbackResponse(suggestion.getId(), suggestion.getStatus(), helpful);
    }

    /** Проверка для создания обращения из ассистента: ответ должен принадлежать этому клиенту. */
    @Transactional(readOnly = true)
    public void requireOwnAnswer(Long suggestionId, Long userId) {
        suggestions.findByIdAndTypeAndRequestedBy(suggestionId, AiSuggestionType.SELF_SERVICE, userId)
                .orElseThrow(() -> new NotFoundException("Ответ ассистента не найден"));
    }

    private static BigDecimal confidence(Double value) {
        if (value == null || value.isNaN()) {
            return null;
        }
        return BigDecimal.valueOf(Math.max(0.0, Math.min(1.0, value))).setScale(3, RoundingMode.HALF_UP);
    }
}
