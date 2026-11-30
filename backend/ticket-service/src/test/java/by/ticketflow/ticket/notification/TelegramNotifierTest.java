package by.ticketflow.ticket.notification;

import by.ticketflow.contracts.SlaBreached;
import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.notification.application.TelegramNotifications;
import by.ticketflow.ticket.notification.infrastructure.TelegramBotClient;
import by.ticketflow.ticket.notification.infrastructure.TelegramProperties;
import by.ticketflow.ticket.ticket.application.TicketUsageQueryService;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.mockito.Mockito.*;

class TelegramNotifierTest {

    private final WireMockServer server = new WireMockServer(0);
    private final SettingsService settings = mock(SettingsService.class);
    private final TicketUsageQueryService tickets = mock(TicketUsageQueryService.class);
    private final Instant due = Instant.parse("2026-03-02T10:00:00Z");

    @BeforeEach
    void start() {
        server.start();
        when(tickets.telegramContext(11L, 4L)).thenReturn(Optional.of(
                new TicketUsageQueryService.TelegramContext("Инфраструктура", "-10012345", due, "IN_PROGRESS")));
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void resolutionBreachSendsOnlyOperationalFields() {
        when(settings.getBoolean("telegram.enabled")).thenReturn(true);
        server.stubFor(post(urlEqualTo("/botfake-token/sendMessage")).willReturn(okJson("{\"ok\":true}")));

        notifier("fake-token").handle(event("RESOLUTION"));

        server.verify(exactly(1), postRequestedFor(urlEqualTo("/botfake-token/sendMessage"))
                .withRequestBody(matchingJsonPath("$.chat_id", equalTo("-10012345")))
                .withRequestBody(matchingJsonPath("$.disable_web_page_preview", equalTo("true")))
                .withRequestBody(matchingJsonPath("$.text", containing("TF-000011")))
                .withRequestBody(matchingJsonPath("$.text", containing("/tickets/11"))));
    }

    @Test
    void absentTokenDisabledSettingAndFirstResponseSkipDelivery() {
        notifier("fake-token").handle(event("RESOLUTION"));
        when(settings.getBoolean("telegram.enabled")).thenReturn(true);
        notifier("").handle(event("RESOLUTION"));
        notifier("fake-token").handle(event("FIRST_RESPONSE"));

        server.verify(exactly(0), postRequestedFor(anyUrl()));
    }

    @Test
    void telegramServerErrorRetriesOnceAndDoesNotEscapeListener() {
        when(settings.getBoolean("telegram.enabled")).thenReturn(true);
        server.stubFor(post(urlEqualTo("/botfake-token/sendMessage")).willReturn(serverError()));

        notifier("fake-token").handle(event("RESOLUTION"));

        server.verify(exactly(2), postRequestedFor(urlEqualTo("/botfake-token/sendMessage")));
    }

    private TelegramNotifications notifier(String token) {
        var configuration = new TelegramProperties(server.baseUrl(), token, "http://localhost:8080");
        return new TelegramNotifications(settings, tickets, new TelegramBotClient(configuration), configuration);
    }

    private SlaBreached event(String kind) {
        return new SlaBreached(11L, "TF-000011", 2L, 4L, 8L, "CRITICAL", null, kind, due);
    }
}
