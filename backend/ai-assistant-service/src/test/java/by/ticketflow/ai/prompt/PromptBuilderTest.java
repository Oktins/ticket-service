package by.ticketflow.ai.prompt;

import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;
import by.ticketflow.contracts.ArticleRef;
import by.ticketflow.contracts.ReplyDraftRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PromptBuilderTest {

    private static final List<CategoryRef> CATEGORIES = List.of(
            new CategoryRef(1L, "ACCESS", "Доступ и учётные записи", "Проблемы входа и сброс пароля."),
            new CategoryRef(8L, "GENERAL", "Консультация и прочее", null));

    @Test
    @DisplayName("Системная инструкция: роль, категории, правила приоритета и форма JSON")
    void build_systemPrompt() {
        Prompt prompt = PromptBuilder.classification()
                .categories(CATEGORIES)
                .subject("Не могу войти")
                .description("После смены пароля портал не пускает.")
                .build();

        assertThat(prompt.system())
                .contains("ассистент первой линии поддержки")
                .contains("- ACCESS — Доступ и учётные записи: Проблемы входа и сброс пароля.")
                .contains("- GENERAL — Консультация и прочее\n")
                .contains("CRITICAL — массовая авария или полная недоступность сервиса")
                .contains("HIGH — работа сотрудника заблокирована")
                .contains("LOW — консультация или пожелание")
                .contains("MEDIUM — всё остальное")
                .contains("Ответь только JSON-объектом")
                .contains("\"categoryCode\"", "\"priority\"", "\"sentiment\"", "\"summary\"", "\"confidence\"");
    }

    @Test
    @DisplayName("Сообщение пользователя — тема и описание")
    void build_userPrompt() {
        Prompt prompt = PromptBuilder.classification()
                .categories(CATEGORIES)
                .subject("  Не могу войти ")
                .description("Пишите на [EMAIL].")
                .build();

        assertThat(prompt.user()).isEqualTo("Тема: Не могу войти\nОписание: Пишите на [EMAIL].");
        assertThat(prompt.system()).doesNotContain("Не могу войти");
    }

    @Test
    @DisplayName("Без категорий промпт не собирается")
    void build_withoutCategories_fails() {
        assertThatThrownBy(() -> PromptBuilder.classification().subject("x").description("y").build())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("Черновик ответа: правила в инструкции, переписка и статьи в сообщении")
    void build_replyDraft() {
        Prompt prompt = PromptBuilder.replyDraft()
                .subject("Не работает VPN")
                .description("Второй день не подключается\nиз дома.")
                .conversation(List.of(
                        new ReplyDraftRequest.Message("CLIENT", "Ошибка: сервер недоступен"),
                        new ReplyDraftRequest.Message("AGENT", "Какой у вас клиент VPN?")))
                .articles(List.of(new ArticleRef(16L, "Настройка VPN", "Клиент VPN ставится\nиз каталога программ.")))
                .build();

        assertThat(prompt.task()).isEqualTo(LlmTask.REPLY_DRAFT);
        assertThat(prompt.system())
                .contains("вежливо")
                .contains("только на переписку и на переданные статьи")
                .contains("не длиннее 1200 символов")
                .contains("без подписи с именем")
                .contains("\"text\"", "\"usedArticleIds\"");
        assertThat(prompt.user()).isEqualTo("""
                Тема: Не работает VPN
                Описание: Второй день не подключается
                из дома.
                Переписка:
                - Клиент: Ошибка: сервер недоступен
                - Поддержка: Какой у вас клиент VPN?
                Статьи базы знаний:
                [16] Настройка VPN: Клиент VPN ставится из каталога программ.""");
    }

    @Test
    @DisplayName("Черновик без переписки и без статей")
    void build_replyDraft_empty() {
        Prompt prompt = PromptBuilder.replyDraft().subject("Тема").description("Описание").build();

        assertThat(prompt.user()).contains("- сообщений пока нет").endsWith("Статьи базы знаний:\nнет подходящих статей");
    }

    @Test
    @DisplayName("Самообслуживание: ответ только по статьям, форма JSON")
    void build_selfService() {
        Prompt prompt = PromptBuilder.selfService()
                .question("Как сбросить пароль?")
                .articles(List.of(
                        new ArticleRef(15L, "Сброс пароля", "Ссылка «Забыли пароль» на странице входа."),
                        new ArticleRef(17L, "Двухфакторная аутентификация", "Код вводится после пароля.")))
                .build();

        assertThat(prompt.task()).isEqualTo(LlmTask.SELF_SERVICE);
        assertThat(prompt.system())
                .contains("используй только переданные статьи")
                .contains("suggestCreateTicket = true")
                .contains("\"answer\"", "\"confidence\"", "\"suggestCreateTicket\"", "\"usedArticleIds\"");
        assertThat(prompt.user()).isEqualTo("""
                Вопрос: Как сбросить пароль?
                Статьи базы знаний:
                [15] Сброс пароля: Ссылка «Забыли пароль» на странице входа.
                [17] Двухфакторная аутентификация: Код вводится после пароля.""");
    }
}
