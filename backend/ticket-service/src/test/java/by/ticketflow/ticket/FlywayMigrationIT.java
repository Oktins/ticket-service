package by.ticketflow.ticket;

import by.ticketflow.ticket.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FlywayMigrationIT extends IntegrationTestBase {

    private static final List<String> TABLES = List.of(
            "roles", "users", "refresh_tokens", "support_groups", "group_members", "categories",
            "category_keywords", "sla_policies", "business_calendar", "tickets", "ticket_comments",
            "ticket_history", "ai_suggestions", "knowledge_articles", "notifications", "ticket_feedback",
            "outbox_events", "system_settings");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void migrations_applyReferenceDataAndValidateSchema() throws Exception {
        List<String> present = jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                 WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
                """, String.class);
        assertThat(present).containsAll(TABLES);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM roles", Integer.class)).isEqualTo(4);
        // Другие тесты набора создают свои группы и категории, поэтому проверяются сами справочные записи.
        assertThat(jdbc.queryForList("SELECT name FROM support_groups", String.class))
                .contains("Первая линия", "Инфраструктура и сеть", "Прикладная поддержка", "Биллинг");
        assertThat(jdbc.queryForList("SELECT code FROM categories", String.class))
                .contains("ACCESS", "NETWORK", "EMAIL", "HARDWARE", "SOFTWARE", "BILLING", "OUTAGE", "GENERAL");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sla_policies", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM system_settings", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM category_keywords", Integer.class)).isGreaterThanOrEqualTo(48);
        assertThat(jdbc.queryForObject("""
                SELECT obj_description('tickets'::regclass)
                """, String.class)).contains("Обращения");
        assertThat(jdbc.queryForObject("""
                SELECT is_generated FROM information_schema.columns
                 WHERE table_name = 'knowledge_articles' AND column_name = 'search_vector'
                """, String.class)).isEqualTo("ALWAYS");
        assertThat(jdbc.queryForObject("""
                SELECT indexdef FROM pg_indexes WHERE indexname = 'ux_users_email_lower'
                """, String.class)).containsIgnoringCase("lower");
        assertThat(jdbc.queryForObject("""
                SELECT indexdef FROM pg_indexes WHERE indexname = 'ix_tickets_resolution_due_open'
                """, String.class)).contains("WHERE");

        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        var docs = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        Path target = Path.of("..", "..", "docs", "api", "openapi.json");
        Files.createDirectories(target.getParent());
        Files.writeString(target, docs.getResponse().getContentAsString());
        assertThat(target).isRegularFile();
    }
}
