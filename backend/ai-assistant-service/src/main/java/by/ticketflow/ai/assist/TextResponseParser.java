package by.ticketflow.ai.assist;

import by.ticketflow.ai.classification.LlmResponseParser;
import by.ticketflow.ai.classification.LlmResponseValidationException;
import by.ticketflow.contracts.ArticleRef;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Разбор ответов LLM для черновика и самообслуживания. Правила те же, что у классификации:
 * из текста берётся первый JSON-объект, поля проверяются, ответ с нарушением отбрасывается целиком.
 * В {@code usedArticleIds} остаются только номера статей, которые действительно передавались модели.
 */
public class TextResponseParser {

    public static final int DRAFT_LIMIT = 1200;
    public static final int ANSWER_LIMIT = 2000;

    /** Проверенный черновик ответа. */
    public record Draft(String text, List<Long> usedArticleIds) {
    }

    /** Проверенный ответ самообслуживания. */
    public record Answer(String answer, double confidence, boolean suggestCreateTicket, List<Long> usedArticleIds) {
    }

    private final JsonMapper mapper = JsonMapper.builder().build();

    public Draft parseDraft(String content, List<ArticleRef> articles) {
        JsonNode json = read(content);
        String text = text(json, "text");
        return new Draft(clip(text, DRAFT_LIMIT), usedIds(json, articles));
    }

    public Answer parseAnswer(String content, List<ArticleRef> articles) {
        JsonNode json = read(content);
        String answer = text(json, "answer");
        JsonNode confidenceNode = json.get("confidence");
        if (confidenceNode == null || !confidenceNode.isNumber()) {
            throw new LlmResponseValidationException("Нет числового поля confidence");
        }
        double confidence = confidenceNode.asDouble();
        if (Double.isNaN(confidence) || confidence < 0.0 || confidence > 1.0) {
            throw new LlmResponseValidationException("Поле confidence вне диапазона 0..1");
        }
        JsonNode suggest = json.get("suggestCreateTicket");
        if (suggest == null || !suggest.isBoolean()) {
            throw new LlmResponseValidationException("Нет логического поля suggestCreateTicket");
        }
        return new Answer(clip(answer, ANSWER_LIMIT), confidence, suggest.asBoolean(), usedIds(json, articles));
    }

    private JsonNode read(String content) {
        String object = LlmResponseParser.firstJsonObject(content);
        try {
            JsonNode node = mapper.readTree(object);
            if (node == null || !node.isObject()) {
                throw new LlmResponseValidationException("Ответ не является JSON-объектом");
            }
            return node;
        } catch (JacksonException exception) {
            throw new LlmResponseValidationException("Ответ не является корректным JSON");
        }
    }

    private static String text(JsonNode json, String field) {
        JsonNode node = json.get(field);
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new LlmResponseValidationException("Нет поля " + field);
        }
        return node.asString().trim();
    }

    private static List<Long> usedIds(JsonNode json, List<ArticleRef> articles) {
        Set<Long> known = new LinkedHashSet<>();
        articles.forEach(article -> known.add(article.id()));
        Set<Long> used = new LinkedHashSet<>();
        JsonNode ids = json.get("usedArticleIds");
        if (ids != null && ids.isArray()) {
            for (JsonNode id : ids) {
                if (id.isIntegralNumber() && known.contains(id.asLong())) {
                    used.add(id.asLong());
                }
            }
        }
        return new ArrayList<>(used);
    }

    private static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
