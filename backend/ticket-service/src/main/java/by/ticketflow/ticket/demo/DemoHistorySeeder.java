package by.ticketflow.ticket.demo;

import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.sla.application.SlaPolicyProvider;
import by.ticketflow.ticket.sla.application.SlaPolicyView;
import by.ticketflow.ticket.sla.domain.SlaCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Заполняет отчёты согласованной синтетической историей без событий и уведомлений. */
@Slf4j
@Component
@Profile("demo")
@Order(10)
@RequiredArgsConstructor
public class DemoHistorySeeder implements ApplicationRunner {

    private static final Map<String, String> SUBJECTS = Map.of(
            "ACCESS", "Не удаётся войти после смены пароля",
            "NETWORK", "Прерывается подключение к корпоративной сети",
            "EMAIL", "Задержка доставки почты из внешнего домена",
            "HARDWARE", "Рабочая станция не видит периферийное устройство",
            "SOFTWARE", "Требуется установка обновления приложения",
            "BILLING", "Не отображается оплата счёта",
            "OUTAGE", "Портал недоступен нескольким сотрудникам",
            "GENERAL", "Нужна консультация по настройке рабочего места");

    private final JdbcTemplate db;
    private final Clock clock;
    private final SlaCalculator sla;
    private final SlaPolicyProvider policies;

    private record Category(long id, String code, long groupId) {}

    @Override
    @Transactional
    public void run(ApplicationArguments ignored) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MINUTES);
        db.query("select pg_advisory_xact_lock(420370)", (rs, row) -> row);
        Long historical = db.queryForObject("select count(*) from tickets where created_at < ?", Long.class,
                time(now.minus(1, ChronoUnit.DAYS)));
        if (historical != null && historical >= 50) {
            return;
        }

        var clients = db.queryForList("select id from users where email like 'client%@ticketflow.by' order by id", Long.class);
        if (clients.isEmpty()) {
            return;
        }
        var categories = db.query("select id, code, default_group_id from categories where is_active order by id",
                (rs, row) -> new Category(rs.getLong(1), rs.getString(2), rs.getLong(3)));
        var weighted = new ArrayList<>(categories);
        categories.stream().filter(c -> "ACCESS".equals(c.code()) || "NETWORK".equals(c.code()))
                .forEach(c -> { weighted.add(c); weighted.add(c); });
        var random = new Random(42);
        var groupAgents = new HashMap<Long, List<Long>>();
        for (int i = 0; i < 70; i++) {
            var category = weighted.get(random.nextInt(weighted.size()));
            long client = clients.get(random.nextInt(clients.size()));
            var agents = groupAgents.computeIfAbsent(category.groupId(), group -> db.queryForList("""
                    select u.id from group_members gm join users u on u.id = gm.user_id
                      join roles r on r.id = u.role_id and r.code = 'AGENT'
                    where gm.group_id = ? and u.status = 'ACTIVE' order by u.id
                    """, Long.class, group));
            Long agent = agents.isEmpty() ? null : agents.get(random.nextInt(agents.size()));
            var status = status(i);
            if (agent == null && status != TicketStatus.CANCELLED) {
                status = TicketStatus.NEW;
            }
            seedTicket(i, category, client, agent, status, categories, random, now);
        }
        for (int i = 0; i < 25; i++) {
            boolean helpful = i < 15;
            long author = clients.get(i % clients.size());
            Instant askedAt = now.minus(i, ChronoUnit.DAYS).minusSeconds(3600);
            db.update("""
                    insert into ai_suggestions (requested_by, type, status, question, generated_text, helpful,
                        provider, model, latency_ms, decided_by, decided_at, created_at)
                    values (?, 'SELF_SERVICE', ?, 'Как восстановить доступ к личному кабинету?',
                        'Воспользуйтесь инструкцией по восстановлению доступа.', ?, 'mock', 'mock-text-v1', ?, ?, ?, ?)
                    """, author, helpful ? "ACCEPTED" : "REJECTED", helpful, 600 + random.nextInt(3401),
                    author, time(askedAt.plusSeconds(60)), time(askedAt));
        }
        log.info("Prepared 70 historical demo tickets and 25 assistant questions");
    }

    private void seedTicket(int i, Category category, long client, Long selectedAgent, TicketStatus status,
            List<Category> categories, Random random, Instant now) {
        boolean resolved = status == TicketStatus.RESOLVED || status == TicketStatus.CLOSED;
        boolean active = status == TicketStatus.NEW || status == TicketStatus.ASSIGNED
                || status == TicketStatus.IN_PROGRESS || status == TicketStatus.WAITING_CUSTOMER;
        Priority priority = switch (random.nextInt(10)) {
            case 0 -> Priority.CRITICAL;
            case 1, 2 -> Priority.HIGH;
            case 3, 4 -> Priority.LOW;
            default -> Priority.MEDIUM;
        };
        if (active && i % 4 == 0) {
            priority = Priority.LOW;
        }
        var policy = policies.active(priority);
        var date = now.atZone(SlaCalculator.MINSK).toLocalDate().minusDays(
                active && i % 4 == 0 ? 1 : 5 + random.nextInt(25));
        Instant created = date.atTime(9 + random.nextInt(3), random.nextInt(4) * 15)
                .atZone(SlaCalculator.MINSK).toInstant();
        if (status == TicketStatus.ASSIGNED && i == 48 || status == TicketStatus.IN_PROGRESS && i == 54) {
            created = atRiskCreation(now, policy, created);
        }
        Instant firstDue = sla.addBusinessMinutes(created, policy.firstResponseMinutes());
        Instant warning = sla.addBusinessMinutes(created, Math.round(policy.resolutionMinutes() * 0.8));
        Instant due = sla.addBusinessMinutes(created, policy.resolutionMinutes());
        boolean late = (resolved || active) && i % 7 == 0;
        Instant first = status == TicketStatus.NEW || status == TicketStatus.CANCELLED
                ? null : created.plusSeconds(30 * 60L);
        Instant resolvedAt = resolved ? (late ? due.plusSeconds(3600) :
                sla.addBusinessMinutes(created, policy.resolutionMinutes() / 2)) : null;
        if (resolvedAt != null && resolvedAt.isAfter(now)) {
            resolvedAt = now.minusSeconds(60);
        }
        Instant closedAt = status == TicketStatus.CLOSED
                ? min(now, resolvedAt.plusSeconds(3600)) : null;
        Instant pausedAt = status == TicketStatus.WAITING_CUSTOMER ? created.plusSeconds(7200) : null;
        Instant slaReference = pausedAt == null ? now : pausedAt;
        String slaStatus = resolved
                ? (resolvedAt.isAfter(due) ? "BREACHED" : "MET")
                : active && !due.isAfter(slaReference) ? "BREACHED"
                : active && !warning.isAfter(slaReference) ? "AT_RISK" : "ON_TRACK";
        Long agent = status == TicketStatus.NEW || status == TicketStatus.CANCELLED ? null : selectedAgent;
        int reopen = resolved && i % 11 == 0 ? 1 : 0;
        String subject = SUBJECTS.getOrDefault(category.code(), "Запрос в службу поддержки");
        Long id = db.queryForObject("""
                insert into tickets (number, subject, description, status, priority, channel, client_id, category_id,
                    group_id, assignee_id, sla_policy_id, first_response_due_at, resolution_warning_at,
                    resolution_due_at, first_responded_at, first_response_breached, sla_status, sla_paused_at,
                    assigned_at, resolved_at, closed_at, reopen_count, created_at, updated_at)
                values ('TF-' || lpad(nextval('ticket_number_seq')::text, 6, '0'), ?, ?, ?, ?, 'PORTAL',
                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, Long.class, subject + " · пример " + (i + 1),
                subject + ". Ситуация повторилась при работе с корпоративным сервисом. Просим проверить.",
                status.name(), priority.name(), client, category.id(), category.groupId(), agent, policy.id(),
                time(firstDue), time(warning), time(due), time(first),
                !firstDue.isAfter(slaReference) && (first == null || first.isAfter(firstDue)),
                slaStatus, time(pausedAt), agent == null ? null : time(created.plusSeconds(600)),
                time(resolvedAt), time(closedAt), reopen, time(created),
                time(closedAt == null ? resolvedAt == null ? slaReference : resolvedAt : closedAt));
        history(id, "CREATED", null, "NEW", client, created);
        if (agent != null) {
            Instant assigned = created.plusSeconds(600);
            history(id, "ASSIGNED", null, agent.toString(), null, assigned);
            history(id, "STATUS_CHANGED", "NEW", "ASSIGNED", null, assigned);
            if (status != TicketStatus.ASSIGNED) {
                history(id, "STATUS_CHANGED", "ASSIGNED", "IN_PROGRESS", agent, created.plusSeconds(1200));
            }
            if (resolved) {
                history(id, "STATUS_CHANGED", "IN_PROGRESS", "RESOLVED", agent,
                        reopen > 0 ? min(resolvedAt, created.plusSeconds(3600)) : resolvedAt);
                if (reopen > 0) {
                    history(id, "REOPENED", "RESOLVED", "IN_PROGRESS", client,
                            min(resolvedAt, created.plusSeconds(5400)));
                    history(id, "STATUS_CHANGED", "IN_PROGRESS", "RESOLVED", agent, resolvedAt);
                }
            }
        }
        if (status == TicketStatus.CLOSED) {
            history(id, "STATUS_CHANGED", "RESOLVED", "CLOSED", client, closedAt);
        } else if (status == TicketStatus.CANCELLED) {
            history(id, "STATUS_CHANGED", "NEW", "CANCELLED", client, created.plusSeconds(3600));
        } else if (pausedAt != null) {
            history(id, "STATUS_CHANGED", "IN_PROGRESS", "WAITING_CUSTOMER", agent, pausedAt);
        }
        comment(id, client, subject + ". Подскажите, как устранить проблему.", created.plusSeconds(60));
        comment(id, agent, agent == null ? "Обращение зарегистрировано службой поддержки." :
                "Проверили настройки. Подготовили рекомендации и уточнили детали.", created.plusSeconds(1800));
        if (resolved) {
            comment(id, agent, "Решение проверено. Если проблема повторится, сообщите об этом.", resolvedAt);
        }
        if (status == TicketStatus.CLOSED && i % 10 < 7) {
            db.update("insert into ticket_feedback (ticket_id, rating, created_at) values (?, ?, ?)",
                    id, i % 3 == 0 ? 4 : 5, time(closedAt));
        }
        if (i % 10 != 9) {
            seedClassification(id, i, category, categories, priority, created, random);
        }
    }

    /** Подбирает рабочее окно, где предупреждение уже наступило, а срок ещё действует. */
    private Instant atRiskCreation(Instant now, SlaPolicyView policy, Instant fallback) {
        var today = now.atZone(SlaCalculator.MINSK).toLocalDate();
        long warningMinutes = Math.round(policy.resolutionMinutes() * 0.8);
        for (int day = 1; day <= 15; day++) {
            for (int hour = 9; hour <= 17; hour++) {
                Instant candidate = today.minusDays(day).atTime(hour, 0).atZone(SlaCalculator.MINSK).toInstant();
                if (!sla.addBusinessMinutes(candidate, warningMinutes).isAfter(now)
                        && sla.addBusinessMinutes(candidate, policy.resolutionMinutes()).isAfter(now)) {
                    return candidate;
                }
            }
        }
        return fallback;
    }

    private void seedClassification(long id, int i, Category category, List<Category> categories,
            Priority priority, Instant created, Random random) {
        int variant = i % 20;
        String state = variant < 11 ? "APPLIED" : variant < 13 ? "ACCEPTED" :
                variant < 15 ? "MODIFIED" : variant == 15 ? "REJECTED" : variant == 16 ? "FAILED" : "PENDING";
        long suggested = i % 6 == 0 ? categories.get((categories.indexOf(category) + 1) % categories.size()).id()
                : category.id();
        boolean mock = i % 2 == 0;
        db.update("""
                insert into ai_suggestions (ticket_id, type, status, suggested_category_id, suggested_priority,
                    sentiment, summary, confidence, provider, model, latency_ms, created_at)
                values (?, 'CLASSIFICATION', ?, ?, ?, 'NEUTRAL', ?, 0.810, ?, ?, ?, ?)
                """, id, state, "FAILED".equals(state) ? null : suggested, priority.name(),
                SUBJECTS.getOrDefault(category.code(), "Обращение в поддержку"),
                mock ? "mock" : "openrouter", mock ? "mock-keywords-v1" : "openai/gpt-4o-mini",
                600 + random.nextInt(3401), time(created.plusSeconds(30)));
        if ("APPLIED".equals(state) || "ACCEPTED".equals(state)) {
            history(id, "AI_APPLIED", null, "AI", null, created.plusSeconds(30));
        }
    }

    private void history(long ticketId, String type, String oldValue, String newValue, Long actor, Instant at) {
        db.update("""
                insert into ticket_history (ticket_id, event_type, old_value, new_value, actor_id, created_at)
                values (?, ?, ?, ?, ?, ?)
                """, ticketId, type, oldValue, newValue, actor, time(at));
    }

    private void comment(long ticketId, Long author, String body, Instant at) {
        db.update("""
                insert into ticket_comments (ticket_id, author_id, body, visibility, source, created_at)
                values (?, ?, ?, 'PUBLIC', ?, ?)
                """, ticketId, author, body, author == null ? "SYSTEM" : "MANUAL", time(at));
    }

    private static TicketStatus status(int i) {
        if (i < 38) return TicketStatus.CLOSED;
        if (i < 45) return TicketStatus.RESOLVED;
        if (i < 50) return TicketStatus.ASSIGNED;
        if (i < 57) return TicketStatus.IN_PROGRESS;
        if (i < 63) return TicketStatus.WAITING_CUSTOMER;
        return i < 67 ? TicketStatus.NEW : TicketStatus.CANCELLED;
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static Timestamp time(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
