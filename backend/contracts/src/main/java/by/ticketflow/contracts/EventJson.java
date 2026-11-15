package by.ticketflow.contracts;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.UUID;

/**
 * JSON-представление конверта события (Jackson 3). Неизвестные поля игнорируются,
 * чтобы потребитель переживал добавление полей производителем.
 */
public final class EventJson {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private EventJson() {
    }

    public static String write(EventEnvelope<?> envelope) {
        try {
            return MAPPER.writeValueAsString(envelope);
        } catch (JacksonException exception) {
            throw new EventFormatException("Событие не сериализуется в JSON", exception);
        }
    }

    /** Читает только тип события, не разбирая payload. */
    public static String eventType(String json) {
        return text(tree(json), "eventType");
    }

    public static <T> EventEnvelope<T> read(String json, Class<T> payloadType) {
        JsonNode root = tree(json);
        JsonNode payload = root.get("payload");
        if (payload == null || !payload.isObject()) {
            throw new EventFormatException("В событии нет payload");
        }
        try {
            return new EventEnvelope<>(
                    UUID.fromString(text(root, "eventId")),
                    text(root, "eventType"),
                    Instant.parse(text(root, "occurredAt")),
                    root.path("version").asInt(EventEnvelope.CURRENT_VERSION),
                    MAPPER.treeToValue(payload, payloadType));
        } catch (JacksonException | IllegalArgumentException | DateTimeException exception) {
            throw new EventFormatException("Событие не соответствует контракту", exception);
        }
    }

    private static JsonNode tree(String json) {
        if (json == null || json.isBlank()) {
            throw new EventFormatException("Пустое сообщение");
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JacksonException exception) {
            throw new EventFormatException("Сообщение не является JSON", exception);
        }
        if (root == null || !root.isObject()) {
            throw new EventFormatException("Сообщение не является JSON-объектом");
        }
        return root;
    }

    private static String text(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new EventFormatException("В событии нет поля " + field);
        }
        return node.asString();
    }
}
