package by.ticketflow.ticket.routing.infrastructure;

import by.ticketflow.ticket.routing.domain.AgentLoad;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Запрос Q2 (SPEC §6.5): активная нагрузка агентов группы одним запросом.
 */
@Repository
public class AgentLoadRepository {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Кандидаты группы — только активные пользователи с ролью AGENT. Агент без обращений
     * попадает в результат благодаря LEFT JOIN с нулевой нагрузкой.
     */
    @SuppressWarnings("unchecked")
    public List<AgentLoad> findByGroup(Long groupId) {
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT u.id,
                               COUNT(t.id) FILTER (
                                   WHERE t.status IN ('ASSIGNED', 'IN_PROGRESS', 'WAITING_CUSTOMER')) AS active_tickets,
                               MAX(t.assigned_at) AS last_assigned_at
                        FROM group_members gm
                        JOIN users u ON u.id = gm.user_id
                        JOIN roles r ON r.id = u.role_id
                        LEFT JOIN tickets t ON t.assignee_id = u.id
                        WHERE gm.group_id = :groupId
                          AND r.code = 'AGENT'
                          AND u.status = 'ACTIVE'
                        GROUP BY u.id
                        ORDER BY u.id
                        """)
                .setParameter("groupId", groupId)
                .getResultList();
        return rows.stream()
                .map(row -> new AgentLoad(
                        ((Number) row[0]).longValue(),
                        ((Number) row[1]).longValue(),
                        toInstant(row[2])))
                .toList();
    }

    private static Instant toInstant(Object value) {
        return switch (value) {
            case null -> null;
            case Instant instant -> instant;
            case OffsetDateTime dateTime -> dateTime.toInstant();
            case Timestamp timestamp -> timestamp.toInstant();
            default -> throw new IllegalStateException("Неожиданный тип времени: " + value.getClass());
        };
    }
}
