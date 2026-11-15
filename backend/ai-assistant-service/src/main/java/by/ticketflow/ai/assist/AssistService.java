package by.ticketflow.ai.assist;

import by.ticketflow.ai.classification.LlmResponseValidationException;
import by.ticketflow.ai.llm.LlmClient;
import by.ticketflow.ai.llm.LlmResponse;
import by.ticketflow.ai.metrics.AiMetrics;
import by.ticketflow.ai.pii.PiiMasker;
import by.ticketflow.ai.prompt.LlmTask;
import by.ticketflow.ai.prompt.Prompt;
import by.ticketflow.ai.prompt.PromptBuilder;
import by.ticketflow.contracts.ArticleRef;
import by.ticketflow.contracts.ReplyDraftRequest;
import by.ticketflow.contracts.ReplyDraftResponse;
import by.ticketflow.contracts.SelfServiceRequest;
import by.ticketflow.contracts.SelfServiceResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Function;

/**
 * Синхронные функции ассистента: черновик ответа агенту и ответ клиенту по базе знаний.
 * Перед обращением к модели тексты маскируются; при невалидном ответе запрос повторяется один раз.
 * Ничего клиенту сам не публикует: результат возвращается ticket-service (human-in-the-loop).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistService {

    public static final String RULES_PROVIDER = "rules";
    public static final String NO_ARTICLES_ANSWER =
            "В базе знаний нет ответа на этот вопрос. Рекомендуем создать обращение.";
    private static final int VALIDATION_ATTEMPTS = 2;

    private final PiiMasker masker;
    private final LlmClient llmClient;
    private final TextResponseParser parser;
    private final AiMetrics metrics;

    public ReplyDraftResponse replyDraft(ReplyDraftRequest request) {
        List<ArticleRef> articles = articles(request.articles());
        List<ReplyDraftRequest.Message> conversation = request.conversation() == null ? List.of()
                : request.conversation().stream()
                        .map(message -> new ReplyDraftRequest.Message(message.authorRole(), masker.mask(message.text())))
                        .toList();
        Prompt prompt = PromptBuilder.replyDraft()
                .subject(masker.mask(request.subject()))
                .description(masker.mask(request.description()))
                .conversation(conversation)
                .articles(articles)
                .build();
        Outcome<TextResponseParser.Draft> outcome =
                call(LlmTask.REPLY_DRAFT, prompt, content -> parser.parseDraft(content, articles));
        log.info("Reply draft for ticket id {} prepared by {} in {} ms",
                request.ticketId(), llmClient.provider(), outcome.latencyMs());
        return new ReplyDraftResponse(
                outcome.value().text(), outcome.value().usedArticleIds(), llmClient.provider(), outcome.model(),
                outcome.latencyMs(), outcome.promptTokens(), outcome.completionTokens());
    }

    public SelfServiceResponse selfService(SelfServiceRequest request) {
        List<ArticleRef> articles = articles(request.articles());
        if (articles.isEmpty()) {
            // Отвечать не по чему: модель не вызывается, чтобы она не выдумала ответ.
            long started = System.nanoTime();
            long latency = metrics.record(LlmTask.SELF_SERVICE, AiMetrics.SUCCESS, RULES_PROVIDER, started, null, null);
            return new SelfServiceResponse(NO_ARTICLES_ANSWER, 0.0, true, List.of(), RULES_PROVIDER, null, latency);
        }
        Prompt prompt = PromptBuilder.selfService()
                .question(masker.mask(request.question()))
                .articles(articles)
                .build();
        Outcome<TextResponseParser.Answer> outcome =
                call(LlmTask.SELF_SERVICE, prompt, content -> parser.parseAnswer(content, articles));
        TextResponseParser.Answer answer = outcome.value();
        log.info("Self-service answer prepared by {} in {} ms, suggestCreateTicket={}",
                llmClient.provider(), outcome.latencyMs(), answer.suggestCreateTicket());
        return new SelfServiceResponse(
                answer.answer(), answer.confidence(), answer.suggestCreateTicket(), answer.usedArticleIds(),
                llmClient.provider(), outcome.model(), outcome.latencyMs());
    }

    private <T> Outcome<T> call(LlmTask task, Prompt prompt, Function<String, T> parse) {
        long started = System.nanoTime();
        Integer promptTokens = null;
        Integer completionTokens = null;
        String model = llmClient.model();
        try {
            LlmResponseValidationException last = null;
            for (int attempt = 1; attempt <= VALIDATION_ATTEMPTS; attempt++) {
                LlmResponse response = llmClient.complete(prompt);
                promptTokens = sum(promptTokens, response.promptTokens());
                completionTokens = sum(completionTokens, response.completionTokens());
                if (response.model() != null) {
                    model = response.model();
                }
                try {
                    T value = parse.apply(response.content());
                    long latency = metrics.record(task, AiMetrics.SUCCESS, llmClient.provider(), started,
                            promptTokens, completionTokens);
                    return new Outcome<>(value, model, latency, promptTokens, completionTokens);
                } catch (LlmResponseValidationException exception) {
                    last = exception;
                    log.warn("Invalid LLM response for {}, attempt {} of {}: {}",
                            task, attempt, VALIDATION_ATTEMPTS, exception.getMessage());
                }
            }
            throw new AssistUnavailableException("Ответ модели не прошёл проверку: " + last.getMessage());
        } catch (RuntimeException exception) {
            metrics.record(task, AiMetrics.FAILED, llmClient.provider(), started, promptTokens, completionTokens);
            throw exception instanceof AssistUnavailableException
                    ? exception
                    : new AssistUnavailableException(exception.getMessage());
        }
    }

    private List<ArticleRef> articles(List<ArticleRef> articles) {
        return articles == null ? List.of() : articles.stream()
                .filter(article -> article != null && article.id() != null)
                .map(article -> new ArticleRef(article.id(), article.title(), masker.mask(article.excerpt())))
                .toList();
    }

    private static Integer sum(Integer total, Integer part) {
        if (part == null) {
            return total;
        }
        return total == null ? part : total + part;
    }

    private record Outcome<T>(T value, String model, long latencyMs, Integer promptTokens, Integer completionTokens) {
    }
}
