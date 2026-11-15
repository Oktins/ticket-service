package by.ticketflow.ai.llm;

import by.ticketflow.ai.assist.TextResponseParser;
import by.ticketflow.ai.classification.ClassificationResult;
import by.ticketflow.ai.classification.LlmResponseParser;
import by.ticketflow.ai.prompt.Prompt;
import by.ticketflow.ai.prompt.PromptBuilder;
import by.ticketflow.contracts.ArticleRef;
import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class MockLlmClientTest {

    private static final List<CategoryRef> CATEGORIES = Stream.of(
                    "ACCESS", "NETWORK", "EMAIL", "HARDWARE", "SOFTWARE", "BILLING", "OUTAGE", "GENERAL")
            .map(code -> new CategoryRef((long) code.hashCode(), code, code, null))
            .toList();

    private final MockLlmClient client = new MockLlmClient(0);
    private final LlmResponseParser parser = new LlmResponseParser();
    private final TextResponseParser textParser = new TextResponseParser();
    private final List<ArticleRef> articles = List.of(
            new ArticleRef(16L, "Настройка VPN", "Клиент VPN ставится из корпоративного каталога программ."),
            new ArticleRef(18L, "Не приходит почта", "Проверьте квоту ящика."));

    @Test
    @DisplayName("Уверенное совпадение: категория по словарю, уверенность 0.92")
    void complete_confidentMatch() {
        ClassificationResult result = classify("Не могу войти", "Забыл пароль от учётной записи, сбросьте его. Спасибо!");

        assertThat(result.categoryCode()).isEqualTo("ACCESS");
        assertThat(result.confidence()).isEqualTo(0.92);
        assertThat(result.priority()).isEqualTo("MEDIUM");
        assertThat(result.sentiment()).isEqualTo("POSITIVE");
        assertThat(result.summary()).isEqualTo("Забыл пароль от учётной записи, сбросьте его.");
    }

    @Test
    @DisplayName("Нет совпадений: GENERAL и уверенность 0.55")
    void complete_noMatch() {
        ClassificationResult result = classify("Странное", "Что-то случилось, не понимаю что именно");

        assertThat(result.categoryCode()).isEqualTo("GENERAL");
        assertThat(result.confidence()).isEqualTo(0.55);
        assertThat(result.sentiment()).isEqualTo("NEUTRAL");
    }

    @Test
    @DisplayName("Слабое совпадение: уверенность 0.55")
    void complete_weakMatch() {
        ClassificationResult result = classify("Мышь", "Купите, пожалуйста, новую мышь в кабинет");

        assertThat(result.categoryCode()).isEqualTo("HARDWARE");
        assertThat(result.confidence()).isEqualTo(0.55);
    }

    @Test
    @DisplayName("Маркеры критичности и срочности задают приоритет")
    void complete_priorityMarkers() {
        assertThat(classify("Авария", "Портал не работает у всех сотрудников офиса").priority()).isEqualTo("CRITICAL");
        assertThat(classify("VPN", "Срочно нужен VPN для удалённой работы").priority()).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("Маркеры недовольства дают NEGATIVE")
    void complete_negativeSentiment() {
        assertThat(classify("Почта", "Сколько можно ждать, письма не приходят третий день").sentiment()).isEqualTo("NEGATIVE");
        assertThat(classify("Принтер", "Принтер опять не печатает!!!").sentiment()).isEqualTo("NEGATIVE");
    }

    @Test
    @DisplayName("Одинаковый текст — одинаковый ответ; резюме не длиннее 300 символов")
    void complete_isDeterministic() {
        Prompt prompt = new Prompt("system", "Тема: Длинное\nОписание: " + "очень длинное описание без точки ".repeat(20));

        LlmResponse first = client.complete(prompt);
        LlmResponse second = client.complete(prompt);

        assertThat(first).isEqualTo(second);
        assertThat(parser.parse(first.content(), CATEGORIES).summary()).hasSize(300);
        assertThat(client.provider()).isEqualTo("mock");
    }

    @Test
    @DisplayName("Черновик: шаблон с темой и пересказом первой статьи")
    void complete_replyDraftWithArticles() {
        Prompt prompt = PromptBuilder.replyDraft()
                .subject("Не работает VPN")
                .description("Не подключается из дома")
                .articles(articles)
                .build();

        TextResponseParser.Draft draft = textParser.parseDraft(client.complete(prompt).content(), articles);

        assertThat(draft.text())
                .startsWith("Здравствуйте! По вашему обращению «Не работает VPN» рекомендуем следующее. Клиент VPN ставится")
                .doesNotContain("Проверьте квоту");
        assertThat(draft.usedArticleIds()).containsExactly(16L);
    }

    @Test
    @DisplayName("Черновик без статей: просьба уточнить детали")
    void complete_replyDraftWithoutArticles() {
        Prompt prompt = PromptBuilder.replyDraft().subject("Странная ошибка").description("Что-то сломалось").build();

        TextResponseParser.Draft draft = textParser.parseDraft(client.complete(prompt).content(), List.of());

        assertThat(draft.text()).contains("«Странная ошибка»").contains("Уточните, пожалуйста, детали");
        assertThat(draft.usedArticleIds()).isEmpty();
    }

    @Test
    @DisplayName("Самообслуживание: выдержка из лучшей статьи с уверенностью 0.8")
    void complete_selfServiceWithArticles() {
        Prompt prompt = PromptBuilder.selfService().question("Не работает VPN из дома").articles(articles).build();

        TextResponseParser.Answer answer = textParser.parseAnswer(client.complete(prompt).content(), articles);

        assertThat(answer.answer()).startsWith("По статье «Настройка VPN»: Клиент VPN ставится");
        assertThat(answer.confidence()).isEqualTo(0.8);
        assertThat(answer.suggestCreateTicket()).isFalse();
        assertThat(answer.usedArticleIds()).containsExactly(16L);
    }

    @Test
    @DisplayName("Самообслуживание без статей: совет создать обращение")
    void complete_selfServiceWithoutArticles() {
        Prompt prompt = PromptBuilder.selfService().question("Как заказать пропуск?").build();

        TextResponseParser.Answer answer = textParser.parseAnswer(client.complete(prompt).content(), List.of());

        assertThat(answer.suggestCreateTicket()).isTrue();
        assertThat(answer.answer()).contains("Рекомендуем создать обращение");
        assertThat(answer.usedArticleIds()).isEmpty();
    }

    private ClassificationResult classify(String subject, String description) {
        Prompt prompt = new Prompt("system", "Тема: " + subject + "\nОписание: " + description);
        return parser.parse(client.complete(prompt).content(), CATEGORIES);
    }
}
