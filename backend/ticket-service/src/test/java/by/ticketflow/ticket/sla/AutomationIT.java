package by.ticketflow.ticket.sla;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.sla.application.SlaMonitorService;
import by.ticketflow.ticket.support.IntegrationTestBase;
import by.ticketflow.ticket.ticket.application.TicketService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class AutomationIT extends IntegrationTestBase {

    @Autowired
    JdbcTemplate db;
    @Autowired
    SlaMonitorService monitor;
    @Autowired
    TicketService tickets;

    @Test
    void boundariesEscalateOncePreserveDueDatesAndWriteOutbox() {
        var client = createUser(UserRole.CLIENT);
        Instant firstDue = Instant.parse("2026-03-02T08:00:00Z");
        Instant warning = Instant.parse("2026-03-02T09:00:00Z");
        Instant due = Instant.parse("2026-03-02T10:00:00Z");
        long id = db.queryForObject("""
                insert into tickets (number, subject, description, status, client_id, priority,
                    first_response_due_at, resolution_warning_at, resolution_due_at, created_at)
                values ('TF-TEST-SLA', 'Порог SLA', 'Проверка границ и записи истории', 'NEW', ?, 'HIGH', ?, ?, ?, ?)
                returning id
                """, Long.class, client.getId(), Timestamp.from(firstDue), Timestamp.from(warning),
                Timestamp.from(due), Timestamp.from(firstDue.minusSeconds(3600)));
        assertThat(monitor.check(id, firstDue)).containsExactly("FIRST_RESPONSE");
        assertThat(monitor.check(id, warning)).isEmpty();
        assertThat(db.queryForObject("select sla_status from tickets where id=?", String.class, id)).isEqualTo("AT_RISK");
        assertThat(monitor.check(id, due)).containsExactly("RESOLUTION");
        assertThat(monitor.check(id, due)).isEmpty();
        var row = db.queryForMap("select priority, sla_status, escalation_level, resolution_due_at from tickets where id=?", id);
        assertThat(row).containsEntry("priority", "CRITICAL").containsEntry("sla_status", "BREACHED")
                .containsEntry("escalation_level", 1);
        assertThat(((Timestamp) row.get("resolution_due_at")).toInstant()).isEqualTo(due);
        assertThat(db.queryForObject("select count(*) from ticket_history where ticket_id=?", Integer.class, id)).isEqualTo(4);
        assertThat(db.queryForObject("""
                select count(*) from outbox_events where aggregate_id=? and event_type in ('SlaBreached', 'SlaWarning')
                """, Integer.class, id)).isEqualTo(3);
    }

    @Test
    void autoClosePreservesStatusUntilThreeBusinessDaysAndAddsPublicSystemComment() {
        var client = createUser(UserRole.CLIENT);
        Instant friday = Instant.parse("2026-03-06T07:00:00Z");
        long id = db.queryForObject("""
                insert into tickets (number, subject, description, status, client_id, created_at, resolved_at)
                values ('TF-TEST-CLOSE', 'Автозакрытие', 'Проверка закрытия после выходных', 'RESOLVED', ?, ?, ?)
                returning id
                """, Long.class, client.getId(), Timestamp.from(friday.minusSeconds(3600)), Timestamp.from(friday));
        Instant wednesday = Instant.parse("2026-03-11T07:00:00Z");
        assertThat(tickets.closeAutomatically(id, wednesday.minusSeconds(1), 3)).isFalse();
        assertThat(tickets.closeAutomatically(id, wednesday, 3)).isTrue();
        assertThat(tickets.closeAutomatically(id, wednesday, 3)).isFalse();
        var comment = db.queryForMap("select source, visibility, author_id from ticket_comments where ticket_id=?", id);
        assertThat(comment).containsEntry("source", "SYSTEM").containsEntry("visibility", "PUBLIC")
                .containsEntry("author_id", null);
        assertThat(db.queryForObject("select status from tickets where id=?", String.class, id)).isEqualTo("CLOSED");
    }

    @Test
    void sqlCountsWorkingMinutesExcludingWeekend() {
        var a = Instant.parse("2032-04-23T14:00:00Z");
        var b = Instant.parse("2032-04-26T07:00:00Z");
        assertThat(db.queryForObject("select business_minutes_between(?,?)", Integer.class,
                Timestamp.from(a), Timestamp.from(b))).isEqualTo(120);
        assertThat(db.queryForObject("select business_minutes_between(?,?)", Integer.class,
                Timestamp.from(b), Timestamp.from(a))).isZero();
    }
}
