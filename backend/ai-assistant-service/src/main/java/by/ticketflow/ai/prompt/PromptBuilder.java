package by.ticketflow.ai.prompt;

import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;
import by.ticketflow.contracts.ArticleRef;
import by.ticketflow.contracts.ReplyDraftRequest;

import java.util.ArrayList;
import java.util.List;

/**
 * Сборка промптов для языковой модели (паттерн Builder, SPEC §9).
 *
 * <p>Три вида запросов:</p>
 * <ul>
 *   <li>{@link #classification()} — категория, приоритет, тональность и резюме обращения;</li>
 *   <li>{@link #replyDraft()} — черновик ответа клиенту по переписке и статьям базы знаний;</li>
 *   <li>{@link #selfService()} — ответ на вопрос клиента строго по статьям базы знаний.</li>
 * </ul>
 *
 * <p>Системная инструкция задаёт роль, правила и форму ответа (только JSON). Сообщение
 * пользователя состоит из помеченных блоков: тема, описание, переписка, статьи. Сюда передаётся
 * уже замаскированный текст: строитель ничего не знает о персональных данных.</p>
 */
public final class PromptBuilder {

    public static final String SUBJECT_LABEL = "Тема: ";
    public static final String DESCRIPTION_LABEL = "Описание: ";
    public static final String QUESTION_LABEL = "Вопрос: ";
    public static final String CONVERSATION_LABEL = "Переписка:";
    public static final String ARTICLES_LABEL = "Статьи базы знаний:";
    public static final String NO_ARTICLES = "нет подходящих статей";
    public static final int DRAFT_LIMIT = 1200;

    private final LlmTask task;
    private final List<CategoryRef> categories = new ArrayList<>();
    private final List<ReplyDraftRequest.Message> conversation = new ArrayList<>();
    private final List<ArticleRef> articles = new ArrayList<>();
    private String subject = "";
    private String description = "";
    private String question = "";

    private PromptBuilder(LlmTask task) {
        this.task = task;
    }

    public static PromptBuilder classification() {
        return new PromptBuilder(LlmTask.CLASSIFICATION);
    }

    public static PromptBuilder replyDraft() {
        return new PromptBuilder(LlmTask.REPLY_DRAFT);
    }

    public static PromptBuilder selfService() {
        return new PromptBuilder(LlmTask.SELF_SERVICE);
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

    public PromptBuilder question(String value) {
        question = value == null ? "" : value.trim();
        return this;
    }

    public PromptBuilder conversation(List<ReplyDraftRequest.Message> values) {
        conversation.clear();
        if (values != null) {
            conversation.addAll(values);
        }
        return this;
    }

    public PromptBuilder articles(List<ArticleRef> values) {
        articles.clear();
        if (values != null) {
            articles.addAll(values);
        }
        return this;
    }

    public Prompt build() {
        return switch (task) {
            case CLASSIFICATION -> buildClassification();
            case REPLY_DRAFT -> buildReplyDraft();
            case SELF_SERVICE -> buildSelfService();
        };
    }

    private Prompt buildReplyDraft() {
        String system = "Ты — сотрудник службы поддержки. Подготовь черновик ответа клиенту на русском языке.\n\n"
                + "Правила:\n"
                + "- пиши вежливо и по делу, обращайся на «вы»;\n"
                + "- опирайся только на переписку и на переданные статьи базы знаний, не выдумывай факты, "
                + "сроки и обещания;\n"
                + "- если данных для решения не хватает, попроси клиента уточнить детали;\n"
                + "- не длиннее " + DRAFT_LIMIT + " символов;\n"
                + "- без подписи с именем и без обращения по имени.\n\n"
                + "Ответь только JSON-объектом без пояснений и без оформления Markdown:\n"
                + "{\"text\": \"текст ответа клиенту\", \"usedArticleIds\": [номера использованных статей]}\n"
                + "Номер статьи указан в квадратных скобках перед её заголовком. "
                + "Текст вида [EMAIL], [PHONE], [CARD] — скрытые персональные данные, не пересказывай их.";
        StringBuilder user = new StringBuilder();
        user.append(SUBJECT_LABEL).append(subject).append('\n');
        user.append(DESCRIPTION_LABEL).append(description).append('\n');
        user.append(CONVERSATION_LABEL).append('\n');
        if (conversation.isEmpty()) {
            user.append("- сообщений пока нет\n");
        }
        for (ReplyDraftRequest.Message message : conversation) {
            user.append("- ")
                    .append(ReplyDraftRequest.ROLE_CLIENT.equals(message.authorRole()) ? "Клиент" : "Поддержка")
                    .append(": ").append(oneLine(message.text())).append('\n');
        }
        appendArticles(user);
        return new Prompt(LlmTask.REPLY_DRAFT, system, user.toString().trim());
    }

    private Prompt buildSelfService() {
        String system = "Ты — ассистент службы поддержки. Ответь на вопрос клиента на русском языке.\n\n"
                + "Правила:\n"
                + "- используй только переданные статьи базы знаний, ничего не добавляй от себя;\n"
                + "- отвечай коротко и по шагам, не длиннее 800 символов;\n"
                + "- если статьи не отвечают на вопрос, так и скажи, посоветуй создать обращение "
                + "и поставь suggestCreateTicket = true.\n\n"
                + "Ответь только JSON-объектом без пояснений и без оформления Markdown:\n"
                + "{\"answer\": \"ответ клиенту\", \"confidence\": 0.0-1.0, "
                + "\"suggestCreateTicket\": true|false, \"usedArticleIds\": [номера использованных статей]}\n"
                + "Поле confidence — насколько статьи покрывают вопрос. Номер статьи указан в квадратных "
                + "скобках перед её заголовком. Текст вида [EMAIL], [PHONE], [CARD] — скрытые персональные данные.";
        StringBuilder user = new StringBuilder();
        user.append(QUESTION_LABEL).append(question).append('\n');
        appendArticles(user);
        return new Prompt(LlmTask.SELF_SERVICE, system, user.toString().trim());
    }

    private void appendArticles(StringBuilder user) {
        user.append(ARTICLES_LABEL).append('\n');
        if (articles.isEmpty()) {
            user.append(NO_ARTICLES).append('\n');
        }
        for (ArticleRef article : articles) {
            user.append('[').append(article.id()).append("] ")
                    .append(oneLine(article.title())).append(": ")
                    .append(oneLine(article.excerpt())).append('\n');
        }
    }

    private static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").trim();
    }

    private Prompt buildClassification() {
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
        return new Prompt(LlmTask.CLASSIFICATION, system.toString(), user);
    }
}
