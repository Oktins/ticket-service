package by.ticketflow.ticket.routing.domain;

import by.ticketflow.ticket.common.domain.Priority;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Классификация обращения по правилам — шаг 2 алгоритма 1 (SPEC §8).
 * Работает без ИИ и без сети, поэтому служит резервом при любом отказе LLM.
 *
 * <p>Категория:</p>
 * <ol>
 *   <li>текст = тема + описание в нижнем регистре, «ё» заменяется на «е»;</li>
 *   <li>для каждой категории считается оценка — сумма весов её ключевых слов, которые входят
 *       в текст как подстрока (ключевое слово — основа, например «парол»);</li>
 *   <li>выбирается категория с наибольшей оценкой, при равенстве — с меньшим id;</li>
 *   <li>если наибольшая оценка равна нулю, берётся категория, которую клиент указал при создании
 *       обращения, а если её нет — категория {@code GENERAL}.</li>
 * </ol>
 *
 * <p>Приоритет:</p>
 * <ul>
 *   <li>маркеры критичности («не работает у всех», «авария», «полностью недоступ», «простой») — CRITICAL;</li>
 *   <li>маркеры срочности («срочно», «не работает», «ошибка оплаты») — HIGH;</li>
 *   <li>иначе — MEDIUM.</li>
 * </ul>
 */
public class RuleBasedClassifier {

    public static final String GENERAL_CODE = "GENERAL";

    private static final List<String> CRITICAL_MARKERS =
            List.of("не работает у всех", "авария", "полностью недоступ", "простой");
    private static final List<String> URGENT_MARKERS = List.of("срочно", "не работает", "ошибка оплаты");

    /**
     * Категория с ключевыми словами.
     *
     * @param keywords основа слова → вес 1..5
     */
    public record CategoryRules(Long id, String code, Map<String, Integer> keywords) {
    }

    /**
     * Результат классификации.
     *
     * @param categoryId выбранная категория; {@code null}, если подходящей нет и {@code GENERAL} отсутствует
     * @param score      оценка выбранной категории; 0 — выбрана подсказка клиента или {@code GENERAL}
     */
    public record Result(Long categoryId, Priority priority, int score) {
    }

    /**
     * @param categories     активные категории с ключевыми словами
     * @param hintCategoryId категория, указанная клиентом; учитывается, только если она есть в списке
     */
    public Result classify(String subject, String description, List<CategoryRules> categories, Long hintCategoryId) {
        String text = normalize((subject == null ? "" : subject) + " " + (description == null ? "" : description));

        Long bestId = null;
        int bestScore = 0;
        for (CategoryRules category : categories) {
            int score = score(text, category);
            if (score > bestScore || (score == bestScore && score > 0 && category.id() < bestId)) {
                bestScore = score;
                bestId = category.id();
            }
        }
        if (bestScore == 0) {
            bestId = fallback(categories, hintCategoryId);
        }
        return new Result(bestId, priority(text), bestScore);
    }

    private static int score(String text, CategoryRules category) {
        // «счёт» и «счет» после нормализации совпадают: такое слово учитывается один раз, с большим весом.
        Map<String, Integer> stems = new LinkedHashMap<>();
        category.keywords().forEach((keyword, weight) -> stems.merge(normalize(keyword), weight, Math::max));
        int score = 0;
        for (Map.Entry<String, Integer> stem : stems.entrySet()) {
            if (!stem.getKey().isBlank() && text.contains(stem.getKey())) {
                score += stem.getValue();
            }
        }
        return score;
    }

    private static Long fallback(List<CategoryRules> categories, Long hintCategoryId) {
        if (hintCategoryId != null && categories.stream().anyMatch(category -> category.id().equals(hintCategoryId))) {
            return hintCategoryId;
        }
        return categories.stream()
                .filter(category -> GENERAL_CODE.equals(category.code()))
                .map(CategoryRules::id)
                .findFirst()
                .orElse(null);
    }

    private static Priority priority(String text) {
        if (CRITICAL_MARKERS.stream().anyMatch(text::contains)) {
            return Priority.CRITICAL;
        }
        return URGENT_MARKERS.stream().anyMatch(text::contains) ? Priority.HIGH : Priority.MEDIUM;
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }
}
