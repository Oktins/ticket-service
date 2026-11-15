package by.ticketflow.ai.classification;

import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Разбор и проверка ответа LLM на запрос классификации (SPEC §9).
 *
 * <p>Модель может обернуть JSON в пояснения или в блок {@code ```json ... ```}, поэтому
 * сначала из текста извлекается первый JSON-объект: от первой «{» до парной ей «}» с учётом
 * строк и экранирования. Затем проверяются поля:</p>
 * <ul>
 *   <li>{@code categoryCode} — код из переданного списка категорий;</li>
 *   <li>{@code priority} — LOW, MEDIUM, HIGH или CRITICAL;</li>
 *   <li>{@code sentiment} — POSITIVE, NEUTRAL или NEGATIVE;</li>
 *   <li>{@code confidence} — число от 0 до 1;</li>
 *   <li>{@code summary} — обрезается до 300 символов.</li>
 * </ul>
 *
 * <p>Лишние поля игнорируются. Любое нарушение — {@link LlmResponseValidationException}:
 * ответу, который не прошёл проверку, нельзя доверять даже частично.</p>
 */
public class LlmResponseParser {

    public static final int SUMMARY_LIMIT = 300;

    private static final Set<String> PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final Set<String> SENTIMENTS = Set.of("POSITIVE", "NEUTRAL", "NEGATIVE");

    private final JsonMapper mapper = JsonMapper.builder().build();

    public ClassificationResult parse(String content, List<CategoryRef> categories) {
        JsonNode json = readObject(extractFirstObject(content));

        String code = enumValue(json, "categoryCode");
        CategoryRef category = categories.stream()
                .filter(item -> item.code() != null && item.code().equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> new LlmResponseValidationException("Категория не из списка"));

        String priority = enumValue(json, "priority");
        if (!PRIORITIES.contains(priority)) {
            throw new LlmResponseValidationException("Неизвестный приоритет");
        }
        String sentiment = enumValue(json, "sentiment");
        if (!SENTIMENTS.contains(sentiment)) {
            throw new LlmResponseValidationException("Неизвестная тональность");
        }
        JsonNode confidenceNode = json.get("confidence");
        if (confidenceNode == null || !confidenceNode.isNumber()) {
            throw new LlmResponseValidationException("Нет числового поля confidence");
        }
        double confidence = confidenceNode.asDouble();
        if (Double.isNaN(confidence) || confidence < 0.0 || confidence > 1.0) {
            throw new LlmResponseValidationException("Поле confidence вне диапазона 0..1");
        }
        return new ClassificationResult(
                category.id(), category.code(), priority, sentiment, summary(json.get("summary")), confidence);
    }

    /** Первый JSON-объект в тексте: от первой «{» до парной «}». */
    public static String firstJsonObject(String content) {
        return extractFirstObject(content);
    }

    static String extractFirstObject(String content) {
        if (content == null || content.isBlank()) {
            throw new LlmResponseValidationException("Пустой ответ");
        }
        int start = content.indexOf('{');
        if (start < 0) {
            throw new LlmResponseValidationException("В ответе нет JSON-объекта");
        }
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < content.length(); i++) {
            char symbol = content.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (symbol == '\\') {
                    escaped = true;
                } else if (symbol == '"') {
                    inString = false;
                }
                continue;
            }
            if (symbol == '"') {
                inString = true;
            } else if (symbol == '{') {
                depth++;
            } else if (symbol == '}') {
                depth--;
                if (depth == 0) {
                    return content.substring(start, i + 1);
                }
            }
        }
        throw new LlmResponseValidationException("JSON-объект в ответе не закрыт");
    }

    private JsonNode readObject(String json) {
        try {
            JsonNode node = mapper.readTree(json);
            if (node == null || !node.isObject()) {
                throw new LlmResponseValidationException("Ответ не является JSON-объектом");
            }
            return node;
        } catch (JacksonException exception) {
            throw new LlmResponseValidationException("Ответ не является корректным JSON");
        }
    }

    private static String enumValue(JsonNode json, String field) {
        JsonNode node = json.get(field);
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new LlmResponseValidationException("Нет поля " + field);
        }
        return node.asString().trim().toUpperCase(Locale.ROOT);
    }

    private static String summary(JsonNode node) {
        if (node == null || !node.isString()) {
            return "";
        }
        String text = node.asString().trim();
        return text.length() <= SUMMARY_LIMIT ? text : text.substring(0, SUMMARY_LIMIT);
    }
}
