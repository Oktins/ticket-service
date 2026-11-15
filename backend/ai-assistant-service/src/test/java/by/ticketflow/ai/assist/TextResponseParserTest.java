package by.ticketflow.ai.assist;

import by.ticketflow.ai.classification.LlmResponseValidationException;
import by.ticketflow.contracts.ArticleRef;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextResponseParserTest {

    private static final List<ArticleRef> ARTICLES = List.of(
            new ArticleRef(15L, "Сброс пароля", "…"), new ArticleRef(17L, "Двухфакторная аутентификация", "…"));

    private final TextResponseParser parser = new TextResponseParser();

    @Test
    @DisplayName("Самообслуживание: все поля, JSON в блоке ```json")
    void parseAnswer_valid() {
        String content = """
                ```json
                {"answer":"Откройте страницу входа и нажмите «Забыли пароль».","confidence":0.83,
                 "suggestCreateTicket":false,"usedArticleIds":[15],"note":"лишнее поле"}
                ```""";

        TextResponseParser.Answer answer = parser.parseAnswer(content, ARTICLES);

        assertThat(answer).isEqualTo(new TextResponseParser.Answer(
                "Откройте страницу входа и нажмите «Забыли пароль».", 0.83, false, List.of(15L)));
    }

    @Test
    @DisplayName("Самообслуживание: номера статей, которых не передавали, отбрасываются")
    void parseAnswer_dropsUnknownArticles() {
        String content = """
                {"answer":"Ответ","confidence":1,"suggestCreateTicket":true,"usedArticleIds":[17,999,"15",17]}""";

        assertThat(parser.parseAnswer(content, ARTICLES).usedArticleIds()).containsExactly(17L);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"confidence\":0.5,\"suggestCreateTicket\":false}",
            "{\"answer\":\"  \",\"confidence\":0.5,\"suggestCreateTicket\":false}",
            "{\"answer\":\"Ответ\",\"suggestCreateTicket\":false}",
            "{\"answer\":\"Ответ\",\"confidence\":1.5,\"suggestCreateTicket\":false}",
            "{\"answer\":\"Ответ\",\"confidence\":\"0.5\",\"suggestCreateTicket\":false}",
            "{\"answer\":\"Ответ\",\"confidence\":0.5}",
            "{\"answer\":\"Ответ\",\"confidence\":0.5,\"suggestCreateTicket\":\"нет\"}",
            "Не знаю, что ответить.",
            ""
    })
    @DisplayName("Самообслуживание: неполный или некорректный ответ — ошибка проверки")
    void parseAnswer_invalid(String content) {
        assertThatThrownBy(() -> parser.parseAnswer(content, ARTICLES))
                .isInstanceOf(LlmResponseValidationException.class);
    }

    @Test
    @DisplayName("Черновик: текст и использованные статьи; текст обрезается до 1200 символов")
    void parseDraft_valid() {
        TextResponseParser.Draft draft = parser.parseDraft(
                "Вот черновик: {\"text\":\"Здравствуйте! Сбросьте пароль по ссылке.\",\"usedArticleIds\":[15,17]}", ARTICLES);
        TextResponseParser.Draft longDraft = parser.parseDraft(
                "{\"text\":\"" + "я".repeat(1500) + "\"}", ARTICLES);

        assertThat(draft.text()).isEqualTo("Здравствуйте! Сбросьте пароль по ссылке.");
        assertThat(draft.usedArticleIds()).containsExactly(15L, 17L);
        assertThat(longDraft.text()).hasSize(1200);
        assertThat(longDraft.usedArticleIds()).isEmpty();
    }

    @Test
    @DisplayName("Черновик без текста — ошибка проверки")
    void parseDraft_invalid() {
        assertThatThrownBy(() -> parser.parseDraft("{\"usedArticleIds\":[15]}", ARTICLES))
                .isInstanceOf(LlmResponseValidationException.class)
                .hasMessage("Нет поля text");
    }
}
