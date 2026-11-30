package by.ticketflow.ticket.knowledge.infrastructure;

import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.common.domain.ArticleStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.knowledge.api.KnowledgeDtos.ArticleSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class KnowledgeListRepository {

    private static final String FROM = """
            from knowledge_articles a
            join users u on u.id = a.author_id
            left join categories c on c.id = a.category_id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public PageResponse<ArticleSummary> list(UserRole role, long userId, Long category,
            ArticleStatus status, String query, Pageable page) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId).addValue("category", category)
                .addValue("status", status == null ? null : status.name())
                .addValue("query", query).addValue("size", page.getPageSize())
                .addValue("offset", page.getOffset());
        String visibility = switch (role) {
            case CLIENT -> "a.status = 'PUBLISHED'";
            case AGENT -> "(a.status = 'PUBLISHED' or (a.status = 'DRAFT' and a.author_id = :userId))";
            case SUPERVISOR, ADMIN -> "true";
        };
        boolean ranked = !query.isBlank();
        String textQuery = ranked ? " cross join websearch_to_tsquery('russian', :query) terms " : "";
        String filter = " where " + visibility
                + " and (cast(:category as bigint) is null or a.category_id = :category)"
                + " and (cast(:status as text) is null or a.status = :status)"
                + (ranked ? " and a.search_vector @@ terms" : "");
        String excerpt = ranked
                ? """
                  left(ts_headline('russian', a.content, terms,
                      'StartSel=«, StopSel=», MaxWords=45, MinWords=20, MaxFragments=2'), 400)
                  """
                : "left(a.content, 300)";
        var order = page.getSort().iterator().next();
        String field = switch (order.getProperty()) {
            case "title" -> "a.title";
            case "publishedAt" -> "a.published_at";
            default -> "a.updated_at";
        };
        String sql = "select a.id, a.title, " + excerpt + " as excerpt, a.category_id, c.name as category_name,"
                + " a.author_id, u.full_name, a.status, a.published_at, a.updated_at "
                + FROM + textQuery + filter + " order by " + (ranked ? "ts_rank(a.search_vector, terms) desc, " : "")
                + field + " " + order.getDirection().name() + " nulls last, a.id desc limit :size offset :offset";
        List<ArticleSummary> rows = jdbc.query(sql, params, (rs, index) -> {
            var published = rs.getObject("published_at", OffsetDateTime.class);
            return new ArticleSummary(rs.getLong("id"), rs.getString("title"), rs.getString("excerpt"),
                    rs.getObject("category_id", Long.class), rs.getString("category_name"),
                    rs.getLong("author_id"), rs.getString("full_name"), ArticleStatus.valueOf(rs.getString("status")),
                    published == null ? null : published.toInstant(),
                    rs.getObject("updated_at", OffsetDateTime.class).toInstant());
        });
        long total = jdbc.queryForObject("select count(*) " + FROM + textQuery + filter, params, Long.class);
        return new PageResponse<>(rows, page.getPageNumber(), page.getPageSize(), total,
                (int) Math.ceil((double) total / page.getPageSize()));
    }
}
