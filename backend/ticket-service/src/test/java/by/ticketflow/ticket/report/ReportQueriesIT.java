package by.ticketflow.ticket.report;

import by.ticketflow.ticket.admin.domain.SupportGroup;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import by.ticketflow.ticket.support.MutableClock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReportQueriesIT extends IntegrationTestBase {

    @Autowired
    JdbcTemplate db;

    @Test
    void knownTicketsProduceConsistentReportsDashboardAndCsv() throws Exception {
        var group = new SupportGroup();
        group.setName("Контрольная группа отчётов");
        group.setActive(true);
        long groupId = groupRepository.save(group).getId();

        var agent = createUser(UserRole.AGENT);
        var client = createUser(UserRole.CLIENT);
        long category = categoryId("ACCESS");
        long different = categoryId("NETWORK");
        long first = ticket(groupId, agent.getId(), client.getId(), category, "MET",
                "2026-03-02T09:00:00Z");
        long second = ticket(groupId, agent.getId(), client.getId(), category, "BREACHED",
                "2026-03-02T12:00:00Z");
        db.update("insert into ticket_feedback (ticket_id, rating) values (?, 5), (?, 3)", first, second);
        db.update("""
                insert into ticket_history (ticket_id, event_type, new_value, created_at)
                values (?, 'ASSIGNED', ?, ?), (?, 'ASSIGNED', ?, ?), (?, 'AI_APPLIED', 'AI', ?)
                """, first, agent.getId().toString(), at("2026-03-02T07:05:00Z"),
                second, agent.getId().toString(), at("2026-03-02T07:05:00Z"),
                first, at("2026-03-02T07:01:00Z"));
        db.update("""
                insert into ai_suggestions (ticket_id, type, status, suggested_category_id, latency_ms, created_at)
                values (?, 'CLASSIFICATION', 'APPLIED', ?, 1000, ?), (?, 'CLASSIFICATION', 'MODIFIED', ?, 3000, ?)
                """, first, category, at("2026-03-02T07:01:00Z"), second, different, at("2026-03-02T07:01:00Z"));
        db.update("""
                insert into tickets (number, subject, description, status, client_id, group_id, sla_status,
                    created_at, resolution_due_at)
                values ('TF-REPORT-ACTIVE', 'Активное для сводки', 'Проверка агрегата активных обращений',
                    'NEW', ?, ?, 'AT_RISK', ?, ?)
                """, client.getId(), groupId, at("2026-03-02T07:00:00Z"), at("2026-03-02T12:00:00Z"));

        MutableClock.INSTANCE.set(Instant.parse("2026-03-02T13:00:00Z"));
        String supervisor = "Bearer " + login(createUser(UserRole.SUPERVISOR).getEmail());
        String agentToken = "Bearer " + login(agent.getEmail());
        var base = "/api/v1/reports/";
        for (String path : new String[]{base + "R1", base + "R1/export", "/api/v1/dashboard/sla"}) {
            mockMvc.perform(get(path).header("Authorization", agentToken)).andExpect(status().isForbidden());
        }
        mockMvc.perform(get(base + "R1").header("Authorization", supervisor).param("groupId", "" + groupId)
                        .param("from", "2026-03-02").param("to", "2026-03-03"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totals.resolved").value(2))
                .andExpect(jsonPath("$.totals.sla_percent").value(50.0))
                .andExpect(jsonPath("$.totals.resolution_hours").value(3.5));
        mockMvc.perform(get(base + "R2").header("Authorization", supervisor).param("groupId", "" + groupId)
                        .param("from", "2026-03-02").param("to", "2026-03-03"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows[0].assigned").value(2))
                .andExpect(jsonPath("$.rows[0].csat").value(4.0));
        mockMvc.perform(get(base + "R3").header("Authorization", supervisor).param("groupId", "" + groupId)
                        .param("from", "2026-03-02").param("to", "2026-03-03"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.series[0].created").value(3))
                .andExpect(jsonPath("$.series[1].created").value(0));
        mockMvc.perform(get(base + "R4").header("Authorization", supervisor).param("groupId", "" + groupId)
                        .param("from", "2026-03-02").param("to", "2026-03-03"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows[0].value").value(2))
                .andExpect(jsonPath("$.rows[8].value").value(50.0));
        mockMvc.perform(get("/api/v1/dashboard/sla").header("Authorization", supervisor)
                        .param("groupId", "" + groupId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.counters.active").value(1))
                .andExpect(jsonPath("$.counters.atRisk").value(1))
                .andExpect(jsonPath("$.atRisk[0].number").value("TF-REPORT-ACTIVE"));
        byte[] file = mockMvc.perform(get(base + "R1/export").header("Authorization", supervisor)
                        .param("groupId", "" + groupId).param("from", "2026-03-02").param("to", "2026-03-03"))
                .andExpect(status().isOk()).andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"R1_2026-03-02_2026-03-03.csv\""))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(file).startsWith((byte) 0xef, (byte) 0xbb, (byte) 0xbf);
        assertThat(new String(file, StandardCharsets.UTF_8)).startsWith("\uFEFFГруппа;Приоритет;Решено")
                .contains(";50,00;").contains("\r\n");
        mockMvc.perform(get(base + "R1").header("Authorization", supervisor)
                        .param("from", "2024-01-01").param("to", "2026-03-03")).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(get(base + "R5").header("Authorization", supervisor)).andExpect(status().isNotFound());
        mockMvc.perform(get(base + "R1/export").header("Authorization", supervisor).param("format", "xlsx"))
                .andExpect(status().isBadRequest());
    }

    private long ticket(long group, long agent, long client, long category, String sla, String resolvedAt) {
        return db.queryForObject("""
                insert into tickets (number, subject, description, status, client_id, category_id,
                    group_id, assignee_id, sla_status, created_at, resolved_at, closed_at, first_responded_at,
                    first_response_due_at, resolution_due_at)
                values ('TF-R-' || nextval('ticket_number_seq'), 'Тест результата',
                    'Проверка статистики за контрольный период', 'CLOSED', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                returning id
                """, Long.class, client, category, group, agent, sla, at("2026-03-02T07:00:00Z"),
                at(resolvedAt), at(resolvedAt), at("2026-03-02T07:20:00Z"), at("2026-03-02T08:00:00Z"),
                at("2026-03-02T11:00:00Z"));
    }

    private static Timestamp at(String value) {
        return Timestamp.from(Instant.parse(value));
    }
}
