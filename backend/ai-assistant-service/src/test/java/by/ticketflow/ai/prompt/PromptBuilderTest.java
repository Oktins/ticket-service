package by.ticketflow.ai.prompt;

import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;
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
}
