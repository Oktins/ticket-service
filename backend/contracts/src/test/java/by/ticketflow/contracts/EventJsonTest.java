package by.ticketflow.contracts;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventJsonTest {

    @Test
    @DisplayName("Конверт записывается и читается без потерь")
    void roundTrip_keepsEnvelopeAndPayload() {
        var payload = new TicketAssigned(7L, "TF-000007", 1L, 2L, 3L, "HIGH", null, null, "AI");
        var envelope = EventEnvelope.of(EventTypes.TICKET_ASSIGNED, Instant.parse("2026-11-16T09:00:00Z"), payload);

        String json = EventJson.write(envelope);

        assertThat(json).contains("\"eventType\":\"TicketAssigned\"").contains("\"occurredAt\":\"2026-11-16T09:00:00Z\"");
        assertThat(EventJson.eventType(json)).isEqualTo(EventTypes.TICKET_ASSIGNED);
        assertThat(EventJson.read(json, TicketAssigned.class)).isEqualTo(envelope);
    }

    @Test
    @DisplayName("Неизвестные поля не мешают чтению")
    void read_ignoresUnknownFields() {
        String json = """
                {"eventId":"7b0e6c1e-6f0a-4f0e-9d59-0c1c1f3f9a10","eventType":"AiAnalysisRequested",
                 "occurredAt":"2026-11-16T09:00:00Z","version":1,"extra":true,
                 "payload":{"ticketId":5,"number":"TF-000005","subject":"s","description":"d",
                            "categories":[{"id":1,"code":"ACCESS","name":"n","description":"x","future":1}],
                            "priorities":["LOW"],"future":"x"}}
                """;

        var envelope = EventJson.read(json, AiAnalysisRequested.class);

        assertThat(envelope.payload().categories()).extracting(AiAnalysisRequested.CategoryRef::code).containsExactly("ACCESS");
        assertThat(envelope.payload().priorities()).isEqualTo(List.of("LOW"));
    }

    @Test
    @DisplayName("Мусор вместо конверта — ошибка формата")
    void read_rejectsGarbage() {
        assertThatThrownBy(() -> EventJson.read("not-json", TicketCreated.class)).isInstanceOf(EventFormatException.class);
        assertThatThrownBy(() -> EventJson.read("{\"eventId\":\"x\"}", TicketCreated.class)).isInstanceOf(EventFormatException.class);
        assertThatThrownBy(() -> EventJson.read("", TicketCreated.class)).isInstanceOf(EventFormatException.class);
    }
}
