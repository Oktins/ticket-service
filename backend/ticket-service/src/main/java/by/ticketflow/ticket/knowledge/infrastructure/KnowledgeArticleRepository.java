package by.ticketflow.ticket.knowledge.infrastructure;

import by.ticketflow.ticket.knowledge.domain.KnowledgeArticle;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KnowledgeArticleRepository extends JpaRepository<KnowledgeArticle, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select article from KnowledgeArticle article where article.id = :id")
    java.util.Optional<KnowledgeArticle> findForUpdate(long id);

    long countByAuthor_Id(Long authorId);

    /** Строка результата полнотекстового поиска. */
    interface ArticleHit {

        Long getId();

        String getTitle();

        String getExcerpt();

        Double getRank();
    }

    /**
     * Запрос Q6 (SPEC §6.5): полнотекстовый поиск опубликованных статей с ранжированием {@code ts_rank}.
     * Выдержка — фрагмент текста вокруг найденных слов, совпадения выделены «ёлочками», без HTML.
     */
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT a.id AS id,
                   a.title AS title,
                   ts_headline('russian', a.content, query,
                               'StartSel=«, StopSel=», MaxWords=45, MinWords=20, MaxFragments=2, FragmentDelimiter=" … "') AS excerpt,
                   CAST(ts_rank(a.search_vector, query) AS double precision) AS rank
            FROM knowledge_articles a
            LEFT JOIN categories c ON c.id = a.category_id,
                 websearch_to_tsquery('russian', :query) query
            WHERE a.status = 'PUBLISHED'
              AND a.search_vector @@ query
              AND (CAST(:categoryId AS bigint) IS NULL OR c.id = CAST(:categoryId AS bigint))
            ORDER BY rank DESC, a.id
            LIMIT :limit
            """, nativeQuery = true)
    java.util.List<ArticleHit> search(String query, Long categoryId, int limit);
}
