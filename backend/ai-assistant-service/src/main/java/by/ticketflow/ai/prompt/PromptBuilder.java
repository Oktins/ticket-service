package by.ticketflow.ai.prompt;

import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Сборка промпта классификации обращения (паттерн Builder, SPEC §9).
 *
 * <p>Системная инструкция состоит из четырёх частей:</p>
 * <ol>
 *   <li>роль — ассистент первой линии поддержки;</li>
 *   <li>список категорий в виде {@code CODE — название: описание};</li>
 *   <li>правила выбора приоритета;</li>
 *   <li>требование ответить только JSON заданной формы.</li>
 * </ol>
 *
 * <p>Сообщение пользователя — тема и описание обращения. Сюда передаётся уже
 * замаскированный текст: строитель ничего не знает о персональных данных.</p>
 */
public final class PromptBuilder {

    public static final String SUBJECT_LABEL = "Тема: ";
    public static final String DESCRIPTION_LABEL = "Описание: ";

    private final List<CategoryRef> categories = new ArrayList<>();
    private String subject = "";
    private String description = "";

    private PromptBuilder() {
    }

    public static PromptBuilder classification() {
        return new PromptBuilder();
    }

    public PromptBuilder categories(List<CategoryRef> values) {
        categories.clear();
        if (values != null) {
            categories.addAll(values);
        }
        return this;
    }

    public PromptBuilder subject(String value) {
        subject = value == null ? "" : value.trim();
        return this;
    }

    public PromptBuilder description(String value) {
        description = value == null ? "" : value.trim();
        return this;
    }

    public Prompt build() {
        if (categories.isEmpty()) {
            throw new IllegalStateException("Список категорий пуст");
        }
        StringBuilder system = new StringBuilder();
        system.append("Ты — ассистент первой линии поддержки. Определи категорию, приоритет и тональность ")
                .append("обращения клиента и коротко перескажи его суть.\n\n");
        system.append("Категории (код — название: описание):\n");
        for (CategoryRef category : categories) {
            system.append("- ").append(category.code()).append(" — ").append(category.name());
            if (category.description() != null && !category.description().isBlank()) {
                system.append(": ").append(category.description().trim());
            }
            system.append('\n');
        }
        system.append('\n');
        system.append("Правила приоритета:\n");
        system.append("- CRITICAL — массовая авария или полная недоступность сервиса;\n");
        system.append("- HIGH — работа сотрудника заблокирована или клиент пишет «срочно»;\n");
        system.append("- LOW — консультация или пожелание;\n");
        system.append("- MEDIUM — всё остальное.\n\n");
        system.append("Тональность: POSITIVE, NEUTRAL или NEGATIVE.\n\n");
        system.append("Ответь только JSON-объектом без пояснений и без оформления Markdown:\n");
        system.append("{\"categoryCode\": \"код из списка\", ")
                .append("\"priority\": \"LOW|MEDIUM|HIGH|CRITICAL\", ")
                .append("\"sentiment\": \"POSITIVE|NEUTRAL|NEGATIVE\", ")
                .append("\"summary\": \"суть обращения, до 300 символов\", ")
                .append("\"confidence\": 0.0-1.0}\n");
        system.append("Поле confidence — твоя уверенность в выбранной категории. ")
                .append("Текст в квадратных скобках ([EMAIL], [PHONE], [CARD]) — скрытые персональные данные, не пересказывай их.");
        String user = SUBJECT_LABEL + subject + "\n" + DESCRIPTION_LABEL + description;
        return new Prompt(system.toString(), user);
    }
}
