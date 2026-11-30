package by.ticketflow.ticket.report.infrastructure;

import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.report.api.ReportDtos.AgentLoad;
import by.ticketflow.ticket.report.api.ReportDtos.Counters;
import by.ticketflow.ticket.report.api.ReportDtos.DueTicket;
import by.ticketflow.ticket.report.api.ReportDtos.PriorityLoad;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class ReportRepository {

    private static final String ACTIVE = "('NEW','ASSIGNED','IN_PROGRESS','WAITING_CUSTOMER')";
    private static final String GROUP = "(cast(:groupId as bigint) is null or t.group_id = :groupId)";
    private static final String OPEN_SCOPE = " from tickets t where t.status in " + ACTIVE + " and " + GROUP;
    private static final String RESOLVED = "t.resolved_at >= :start and t.resolved_at < :end";
    private static final String CREATED = "t.created_at >= :start and t.created_at < :end";
    private static final String RESOLUTION_MINUTES =
            "greatest(0, business_minutes_between(t.created_at, t.resolved_at) - t.sla_paused_minutes)";
    private static final String IN_TIME = "(t.resolution_due_at is null or t.resolved_at <= t.resolution_due_at) and t.sla_status <> 'BREACHED'";

    private final NamedParameterJdbcTemplate db;

    public record Period(LocalDate from, LocalDate to, Instant start, Instant end, Long groupId) {}

    private static MapSqlParameterSource params(Period p) {
        return new MapSqlParameterSource().addValue("start", Timestamp.from(p.start()))
                .addValue("end", Timestamp.from(p.end())).addValue("fromDate", p.from())
                .addValue("toDate", p.to()).addValue("groupId", p.groupId());
    }

    public List<Map<String, Object>> sla(Period period) {
        return db.queryForList("""
                with resolved as (
                    select t.group_id, coalesce(g.name, 'Без группы') as group_name, t.priority, (%s) as in_time,
                        t.first_response_breached or (t.first_response_due_at is not null and
                          coalesce(t.first_responded_at, t.resolved_at) > t.first_response_due_at) as first_breach,
                        case when t.first_responded_at is not null then
                            business_minutes_between(t.created_at, t.first_responded_at) end as first_minutes,
                        %s as resolution_minutes
                    from tickets t left join support_groups g on g.id = t.group_id where %s and %s
                )
                select coalesce(group_name, 'Итого') as group_name, priority, grouping(priority) = 1 as total,
                    count(*) as resolved, count(*) filter (where in_time) as in_time,
                    round(100.0 * count(*) filter (where in_time) / nullif(count(*), 0), 2) as sla_percent,
                    count(*) filter (where first_breach) as first_breaches,
                    round(avg(first_minutes) / 60.0, 2) as first_hours,
                    round(avg(resolution_minutes) / 60.0, 2) as resolution_hours
                from resolved group by grouping sets ((group_id, group_name, priority), ())
                order by total, group_name, case priority when 'CRITICAL' then 0 when 'HIGH' then 1
                    when 'MEDIUM' then 2 else 3 end
                """.formatted(IN_TIME, RESOLUTION_MINUTES, RESOLVED, GROUP), params(period));
    }

    public List<Map<String, Object>> agents(Period period) {
        return db.queryForList("""
                with resolved as (
                    select t.assignee_id, count(*) as resolved,
                        round(avg(%s) / 60.0, 2) as resolution_hours,
                        round(100.0 * count(*) filter (where %s) / count(*), 2) as sla_percent,
                        round(avg(f.rating), 2) as csat
                    from tickets t left join ticket_feedback f on f.ticket_id = t.id
                    where %s and %s group by t.assignee_id
                ), assigned as (
                    select h.new_value as agent_key, count(*) as assigned
                    from ticket_history h join tickets t on t.id = h.ticket_id
                    where h.event_type = 'ASSIGNED' and h.created_at >= :start and h.created_at < :end and %s
                    group by h.new_value
                ), active as (
                    select t.assignee_id, count(*) as active %s group by t.assignee_id
                ), reopened as (
                    select t.assignee_id, count(*) as reopened
                    from ticket_history h join tickets t on t.id = h.ticket_id
                    where h.event_type = 'REOPENED' and h.created_at >= :start and h.created_at < :end and %s
                    group by t.assignee_id
                )
                select u.id as agent_id, u.full_name as agent, coalesce(a.assigned, 0) as assigned,
                    coalesce(r.resolved, 0) as resolved, coalesce(x.active, 0) as active,
                    r.resolution_hours, r.sla_percent, r.csat, coalesce(o.reopened, 0) as reopened
                from users u join roles role on role.id = u.role_id and role.code = 'AGENT'
                  left join resolved r on r.assignee_id = u.id
                  left join assigned a on a.agent_key = cast(u.id as text)
                  left join active x on x.assignee_id = u.id left join reopened o on o.assignee_id = u.id
                where (cast(:groupId as bigint) is null or exists (select 1 from group_members gm
                    where gm.user_id = u.id and gm.group_id = :groupId)
                    or r.assignee_id is not null or a.agent_key is not null or x.assignee_id is not null)
                  and (a.assigned > 0 or r.resolved > 0 or x.active > 0 or o.reopened > 0)
                order by u.full_name, u.id
                """.formatted(RESOLUTION_MINUTES, IN_TIME, RESOLVED, GROUP, GROUP, OPEN_SCOPE, GROUP),
                params(period));
    }

    public List<Map<String, Object>> categories(Period period) {
        return db.queryForList("""
                with counts as (
                    select c.id, coalesce(c.name, 'Без категории') as category, count(*) as count
                    from tickets t left join categories c on c.id = t.category_id where %s and %s
                    group by c.id, c.name
                )
                select category, count, round(100.0 * count / sum(count) over (), 2) as share
                from counts order by count desc, category
                """.formatted(CREATED, GROUP), params(period));
    }

    public List<Map<String, Object>> series(Period period) {
        return db.queryForList("""
                with created as (
                    select (t.created_at at time zone 'Europe/Minsk')::date as day, count(*) as n
                    from tickets t where %s and %s group by 1
                ), resolved as (
                    select (t.resolved_at at time zone 'Europe/Minsk')::date as day, count(*) as n
                    from tickets t where %s and %s group by 1
                )
                select d.day::date::text as date, coalesce(c.n, 0) as created, coalesce(r.n, 0) as resolved
                from generate_series(cast(:fromDate as date)::timestamp, cast(:toDate as date)::timestamp,
                    interval '1 day') d(day)
                left join created c on c.day = d.day::date left join resolved r on r.day = d.day::date
                order by d.day
                """.formatted(CREATED, GROUP, RESOLVED, GROUP), params(period));
    }

    public Map<String, Object> ai(Period period) {
        return db.queryForMap("""
                with classified as (
                    select a.status, a.suggested_category_id, t.category_id, a.latency_ms
                    from ai_suggestions a join tickets t on t.id = a.ticket_id
                    where a.type = 'CLASSIFICATION' and a.created_at >= :start and a.created_at < :end and %s
                ), created as (
                    select count(*) as total, count(*) filter (where exists (select 1 from ticket_history h
                        where h.ticket_id = t.id and h.event_type = 'AI_APPLIED')) as automated
                    from tickets t where %s and %s
                ), answered as (
                    select count(*) as questions, count(*) filter (where helpful) as helped
                    from ai_suggestions where type = 'SELF_SERVICE' and created_at >= :start and created_at < :end
                )
                select count(*) as classified, count(*) filter (where status = 'APPLIED') as applied,
                    count(*) filter (where status = 'ACCEPTED') as accepted,
                    count(*) filter (where status = 'MODIFIED') as modified,
                    count(*) filter (where status = 'REJECTED') as rejected,
                    count(*) filter (where status = 'FAILED') as failed,
                    count(*) filter (where status = 'PENDING') as pending,
                    (select round(100.0 * automated / nullif(total, 0), 2) from created) as automation,
                    round(100.0 * count(*) filter (where status <> 'FAILED' and suggested_category_id = category_id)
                        / nullif(count(*) filter (where status <> 'FAILED' and suggested_category_id is not null), 0), 2) as accuracy,
                    round(avg(latency_ms) / 1000.0, 2) as latency,
                    (select questions from answered) as questions, (select helped from answered) as helped,
                    (select round(100.0 * helped / nullif(questions, 0), 2) from answered) as deflection
                from classified
                """.formatted(GROUP, CREATED, GROUP), params(period));
    }

    public Counters counters(Long groupId) {
        return db.queryForObject("""
                select count(*) as active, count(*) filter (where sla_status = 'ON_TRACK') as on_track,
                    count(*) filter (where sla_status = 'AT_RISK') as at_risk,
                    count(*) filter (where sla_status = 'BREACHED') as breached,
                    count(*) filter (where status = 'WAITING_CUSTOMER') as waiting,
                    count(*) filter (where assignee_id is null) as unassigned
                """ + OPEN_SCOPE, new MapSqlParameterSource("groupId", groupId),
                (rs, row) -> new Counters(rs.getLong("active"), rs.getLong("on_track"), rs.getLong("at_risk"),
                        rs.getLong("breached"), rs.getLong("waiting"), rs.getLong("unassigned")));
    }

    public List<DueTicket> dueTickets(Long groupId, Instant now, boolean breached) {
        var params = new MapSqlParameterSource("groupId", groupId).addValue("now", Timestamp.from(now))
                .addValue("slaStatus", breached ? "BREACHED" : "AT_RISK");
        return db.query("""
                select t.id, t.number, t.subject, t.priority, t.status, g.name as group_name,
                    u.full_name as agent_name, t.resolution_due_at, business_minutes_between(t.resolution_due_at,
                        coalesce(t.sla_paused_at, cast(:now as timestamptz))) as overdue_minutes
                from tickets t left join support_groups g on g.id = t.group_id
                    left join users u on u.id = t.assignee_id
                where t.status in %s and %s and t.sla_status = :slaStatus
                order by %s t.resolution_due_at nulls last, t.id limit 20
                """.formatted(ACTIVE, GROUP, breached ? "overdue_minutes desc, " : ""), params,
                (rs, row) -> {
                    Timestamp due = rs.getTimestamp("resolution_due_at");
                    return new DueTicket(rs.getLong("id"), rs.getString("number"), rs.getString("subject"),
                            Priority.valueOf(rs.getString("priority")), TicketStatus.valueOf(rs.getString("status")),
                            rs.getString("group_name"), rs.getString("agent_name"),
                            due == null ? null : due.toInstant(), rs.getInt("overdue_minutes"));
                });
    }

    public List<AgentLoad> load(Long groupId, int limit) {
        return db.query("""
                with active as (select t.assignee_id, count(*) as n from tickets t where t.status in %s
                    group by t.assignee_id)
                select u.id, u.full_name, coalesce(a.n, 0) as active,
                    coalesce(array_agg(g.name order by g.name) filter (where g.id is not null), array[]::varchar[]) as groups
                from users u join roles r on r.id = u.role_id and r.code = 'AGENT'
                    left join group_members gm on gm.user_id = u.id left join support_groups g on g.id = gm.group_id
                    left join active a on a.assignee_id = u.id
                where u.status = 'ACTIVE' and (cast(:groupId as bigint) is null or exists (select 1 from group_members m
                    where m.user_id = u.id and m.group_id = :groupId))
                group by u.id, u.full_name, a.n order by active desc, u.full_name, u.id
                """.formatted(ACTIVE), new MapSqlParameterSource("groupId", groupId),
                (rs, row) -> new AgentLoad(rs.getLong("id"), rs.getString("full_name"), rs.getLong("active"),
                        limit, List.of((String[]) rs.getArray("groups").getArray())));
    }

    public List<PriorityLoad> byPriority(Long groupId) {
        return db.query("""
                with data as (select t.priority, count(*) as active,
                    count(*) filter (where t.sla_status = 'BREACHED') as breached %s group by t.priority)
                select p.priority, coalesce(d.active, 0) as active, coalesce(d.breached, 0) as breached
                from (values ('CRITICAL', 1), ('HIGH', 2), ('MEDIUM', 3), ('LOW', 4)) p(priority, rank)
                    left join data d on d.priority = p.priority order by p.rank
                """.formatted(OPEN_SCOPE), new MapSqlParameterSource("groupId", groupId),
                (rs, row) -> new PriorityLoad(Priority.valueOf(rs.getString("priority")),
                        rs.getLong("active"), rs.getLong("breached")));
    }
}
