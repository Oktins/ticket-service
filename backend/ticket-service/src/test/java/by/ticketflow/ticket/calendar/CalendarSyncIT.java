package by.ticketflow.ticket.calendar;

import by.ticketflow.ticket.calendar.application.BusinessCalendarService;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.support.IntegrationTestBase;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CalendarSyncIT extends IntegrationTestBase {

    private static final WireMockServer WIREMOCK = new WireMockServer(wireMockConfig().dynamicPort());

    static {
        WIREMOCK.start();
    }

    @DynamicPropertySource
    static void calendar(DynamicPropertyRegistry registry) {
        registry.add("ticketflow.calendar.base-url", WIREMOCK::baseUrl);
        registry.add("ticketflow.calendar.read-timeout", () -> "400ms");
        registry.add("ticketflow.calendar.connect-timeout", () -> "400ms");
        registry.add("ticketflow.calendar.retry-backoff", () -> "10ms");
    }

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private BusinessCalendarService calendarService;

    @AfterAll
    static void stopWireMock() {
        WIREMOCK.stop();
    }

    @BeforeEach
    void resetStubs() {
        WIREMOCK.resetAll();
    }

    @Test
    void sync_loadsFixtureAndKeepsManualDay() throws Exception {
        String fixture = new ClassPathResource("wiremock/isdayoff-2026-by.txt").getContentAsString(StandardCharsets.UTF_8).trim();
        stub(2026, 200, fixture, 0);
        String admin = login(createUser(UserRole.ADMIN).getEmail());

        mockMvc.perform(put("/api/v1/admin/calendar/2026-01-07")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dayType":"WORKING"}
                                """))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/admin/calendar/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .param("year", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(365));

        mockMvc.perform(get("/api/v1/admin/calendar")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .param("year", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(365))
                .andExpect(jsonPath("$[?(@.date=='2026-01-01')].dayType").value("NON_WORKING"))
                .andExpect(jsonPath("$[?(@.date=='2026-01-06')].dayType").value("SHORTENED"))
                .andExpect(jsonPath("$[?(@.date=='2026-01-07')].dayType").value("WORKING"))
                .andExpect(jsonPath("$[?(@.date=='2026-01-07')].source").value("MANUAL"));
    }

    @Test
    void sync_code101And199_return503() throws Exception {
        stub(2090, 404, "101", 0);
        stub(2091, 200, "199", 0);
        String admin = login(createUser(UserRole.ADMIN).getEmail());
        mockMvc.perform(post("/api/v1/admin/calendar/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .param("year", "2090"))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(post("/api/v1/admin/calendar/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .param("year", "2091"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void timeout_fallsBackToDefaultAndTicketIsCreated() throws Exception {
        jdbc.update("DELETE FROM business_calendar WHERE calendar_date >= DATE '2026-01-01' AND calendar_date <= DATE '2026-12-31'");
        stub(2026, 200, "0".repeat(365), 2_000);
        var client = createUser(UserRole.CLIENT);
        String token = login(client.getEmail());
        mockMvc.perform(post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"Обращение без календаря","description":"Сервис календаря недоступен, обращение всё равно должно сохраниться.","categoryId":%d}
                                """.formatted(categoryId("GENERAL"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ticket.resolutionDueAt").exists());
        String source = jdbc.queryForObject("""
                SELECT source FROM business_calendar WHERE calendar_date = DATE '2026-03-07'
                """, String.class);
        String dayType = jdbc.queryForObject("""
                SELECT day_type FROM business_calendar WHERE calendar_date = DATE '2026-03-07'
                """, String.class);
        org.assertj.core.api.Assertions.assertThat(source).isEqualTo("DEFAULT");
        org.assertj.core.api.Assertions.assertThat(dayType).isEqualTo("NON_WORKING");
    }

    @Test
    void resync_replacesDefaultAndKeepsManual() throws Exception {
        jdbc.update("DELETE FROM business_calendar WHERE calendar_date >= DATE '2026-01-01' AND calendar_date <= DATE '2026-12-31'");
        stub(2026, 404, "101", 0);
        calendarService.ensurePresent(2026);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT source FROM business_calendar WHERE calendar_date = DATE '2026-03-03'", String.class))
                .isEqualTo("DEFAULT");
        calendarService.override(java.time.LocalDate.of(2026, 8, 15), by.ticketflow.ticket.common.domain.DayType.SHORTENED);

        WIREMOCK.resetAll();
        String fixture = new ClassPathResource("wiremock/isdayoff-2026-by.txt").getContentAsString(StandardCharsets.UTF_8).trim();
        stub(2026, 200, fixture, 0);
        calendarService.resyncYearsWithDefaults();

        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT day_type || ':' || source FROM business_calendar WHERE calendar_date = DATE '2026-08-15'", String.class))
                .isEqualTo("SHORTENED:MANUAL");
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT day_type || ':' || source FROM business_calendar WHERE calendar_date = DATE '2026-03-03'", String.class))
                .isEqualTo("WORKING:ISDAYOFF");
    }

    private static void stub(int year, int status, String body, int delayMs) {
        WIREMOCK.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlPathEqualTo("/api/getdata"))
                .withQueryParam("year", com.github.tomakehurst.wiremock.client.WireMock.equalTo(Integer.toString(year)))
                .willReturn(aResponse().withStatus(status).withBody(body).withFixedDelay(delayMs)));
    }
}
