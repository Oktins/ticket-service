package by.ticketflow.ai.classification;

import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmResponseParserTest {

    private static final List<CategoryRef> CATEGORIES = List.of(
            new CategoryRef(1L, "ACCESS", "Доступ", null),
            new CategoryRef(2L, "NETWORK", "Сеть", null));

    private static final String VALID = """
            {"categoryCode":"NETWORK","priority":"HIGH","sentiment":"NEGATIVE","summary":"Не работает VPN","confidence":0.87}
            """;

    private final LlmResponseParser parser = new LlmResponseParser();

    @Test
    @DisplayName("Чистый JSON разбирается во все поля")
    void parse_plainJson() {
        ClassificationResult result = parser.parse(VALID, CATEGORIES);

        assertThat(result).isEqualTo(new ClassificationResult(2L, "NETWORK", "HIGH", "NEGATIVE", "Не работает VPN", 0.87));
    }

    @Test
    @DisplayName("JSON внутри текста с пояснениями")
    void parse_jsonInsideText() {
        String content = "Вот результат анализа:\n" + VALID + "\nНадеюсь, это поможет. {\"ignored\": true}";

        assertThat(parser.parse(content, CATEGORIES).categoryCode()).isEqualTo("NETWORK");
    }

    @Test
    @DisplayName("JSON в блоке ```json")
    void parse_jsonInCodeFence() {
        String content = "```json\n" + VALID + "```";

        assertThat(parser.parse(content, CATEGORIES).priority()).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("Лишние поля и фигурные скобки внутри строк не мешают")
    void parse_extraFieldsAndBracesInStrings() {
        String content = """
                {"categoryCode":"access","priority":"low","sentiment":"neutral",
                 "summary":"Шаблон {name} и кавычки \\"x\\" в тексте","confidence":1,
                 "reasoning":{"steps":["a","b"]},"language":"ru"}
                """;

        ClassificationResult result = parser.parse(content, CATEGORIES);

        assertThat(result.categoryId()).isEqualTo(1L);
        assertThat(result.categoryCode()).isEqualTo("ACCESS");
        assertThat(result.priority()).isEqualTo("LOW");
        assertThat(result.summary()).isEqualTo("Шаблон {name} и кавычки \"x\" в тексте");
        assertThat(result.confidence()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Резюме обрезается до 300 символов, отсутствующее — пустая строка")
    void parse_summaryLimit() {
        String longSummary = "я".repeat(400);
        String content = VALID.replace("Не работает VPN", longSummary);

        assertThat(parser.parse(content, CATEGORIES).summary()).hasSize(300);
        assertThat(parser.parse("""
                {"categoryCode":"ACCESS","priority":"LOW","sentiment":"NEUTRAL","confidence":0.5}
                """, CATEGORIES).summary()).isEmpty();
    }

    @Test
    @DisplayName("Неизвестная категория — ошибка проверки")
    void parse_unknownCategory() {
        assertInvalid(VALID.replace("NETWORK", "PAYROLL"), "Категория не из списка");
    }

    @Test
    @DisplayName("Неизвестные приоритет и тональность — ошибка проверки")
    void parse_unknownEnums() {
        assertInvalid(VALID.replace("HIGH", "URGENT"), "Неизвестный приоритет");
        assertInvalid(VALID.replace("NEGATIVE", "ANGRY"), "Неизвестная тональность");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.01", "-0.1", "\"0.9\"", "null"})
    @DisplayName("confidence вне 0..1 или не число — ошибка проверки")
    void parse_confidenceOutOfRange(String value) {
        assertThatThrownBy(() -> parser.parse(VALID.replace("0.87", value), CATEGORIES))
                .isInstanceOf(LlmResponseValidationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "Не могу определить категорию.", "{\"categoryCode\":\"ACCESS\"", "[1,2,3]", "{не json}"})
    @DisplayName("Пустой ответ, текст без JSON и оборванный JSON — ошибка проверки")
    void parse_garbage(String content) {
        assertThatThrownBy(() -> parser.parse(content, CATEGORIES))
                .isInstanceOf(LlmResponseValidationException.class);
    }

    @Test
    @DisplayName("null вместо ответа — ошибка проверки")
    void parse_null() {
        assertInvalid(null, "Пустой ответ");
    }

    @Test
    @DisplayName("Нет обязательного поля — ошибка проверки без текста ответа")
    void parse_missingField() {
        assertInvalid("""
                {"categoryCode":"ACCESS","sentiment":"NEUTRAL","summary":"секретный текст","confidence":0.5}
                """, "Нет поля priority");
    }

    private void assertInvalid(String content, String message) {
        assertThatThrownBy(() -> parser.parse(content, CATEGORIES))
                .isInstanceOf(LlmResponseValidationException.class)
                .hasMessage(message);
    }
}
