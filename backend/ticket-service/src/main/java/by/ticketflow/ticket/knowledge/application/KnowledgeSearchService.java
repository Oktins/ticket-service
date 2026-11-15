package by.ticketflow.ticket.knowledge.application;

import by.ticketflow.ticket.knowledge.infrastructure.KnowledgeArticleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Полнотекстовый поиск по опубликованным статьям базы знаний для ИИ-ассистента (FR-04, запрос Q6).
 *
 * <p>Вопрос клиента — обычная фраза, а {@code websearch_to_tsquery} соединяет слова через «И»:
 * статья должна была бы содержать их все. Поэтому слова вопроса соединяются оператором {@code or},
 * а порядок результатов задаёт {@code ts_rank}: выше та статья, где совпало больше слов и где
 * они стоят в заголовке.</p>
 */
@Service
@RequiredArgsConstructor
public class KnowledgeSearchService {

    public static final int EXCERPT_LIMIT = 400;
    private static final int MAX_WORDS = 40;

    private final KnowledgeArticleRepository repository;

    /** Найденная статья с выдержкой. */
    public record FoundArticle(Long id, String title, String excerpt) {
    }

    /**
     * @param categoryId фильтр по категории; {@code null} — все категории
     */
    @Transactional(readOnly = true)
    public List<FoundArticle> search(String text, Long categoryId, int limit) {
        String query = toQuery(text);
        if (query.isEmpty() || limit < 1) {
            return List.of();
        }
        return repository.search(query, categoryId, limit).stream()
                .map(hit -> new FoundArticle(hit.getId(), hit.getTitle(), clip(hit.getExcerpt())))
                .toList();
    }

    /** Слова текста без повторов, соединённые «or»; служебные символы запроса отбрасываются. */
    static String toQuery(String text) {
        if (text == null) {
            return "";
        }
        Set<String> words = Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .filter(word -> word.length() > 1 && !word.equals("or"))
                .limit(MAX_WORDS)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return String.join(" or ", words);
    }

    private static String clip(String excerpt) {
        if (excerpt == null) {
            return "";
        }
        String text = excerpt.replaceAll("\\s+", " ").trim();
        return text.length() <= EXCERPT_LIMIT ? text : text.substring(0, EXCERPT_LIMIT).trim() + "…";
    }
}
