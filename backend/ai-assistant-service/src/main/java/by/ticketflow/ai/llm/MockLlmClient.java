package by.ticketflow.ai.llm;

import by.ticketflow.ai.prompt.Prompt;
import by.ticketflow.ai.prompt.PromptBuilder;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Детерминированная замена LLM: работает без сети, даёт одинаковый ответ на одинаковый текст.
 * Нужна для тестов, локальной разработки и как резерв на защите.
 *
 * <p>Категория выбирается по встроенному словарю основ слов, приоритет и тональность — по маркерам
 * в тексте. Уверенность 0.92 при явном совпадении и 0.55 при слабом или нулевом: так на стенде
 * видны оба пути алгоритма маршрутизации — автоприменение и «ниже порога».</p>
 */
public class MockLlmClient implements LlmClient {

    public static final String MODEL = "mock-keywords-v1";
    static final double CONFIDENT = 0.92;
    static final double WEAK = 0.55;
    private static final int CONFIDENT_SCORE = 3;
    private static final int SUMMARY_LIMIT = 300;

    private static final Map<String, Map<String, Integer>> DICTIONARY = dictionary();

    private static final List<String> CRITICAL_MARKERS =
            List.of("не работает у всех", "авария", "полностью недоступ", "простой");
    private static final List<String> URGENT_MARKERS = List.of("срочно", "не работает", "ошибка оплаты");
    private static final List<String> POSITIVE_MARKERS = List.of("спасибо");
    private static final List<String> NEGATIVE_MARKERS = List.of("безобразие", "сколько можно", "!!!");

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final long latencyMs;

    public MockLlmClient(long latencyMs) {
        this.latencyMs = Math.max(0, latencyMs);
    }

    @Override
    public LlmResponse complete(Prompt prompt) {
        pause();
        String user = prompt.user() == null ? "" : prompt.user();
        return switch (prompt.task()) {
            case CLASSIFICATION -> classify(user);
            case REPLY_DRAFT -> replyDraft(user);
            case SELF_SERVICE -> selfService(user);
        };
    }

    /** Черновик по шаблону: приветствие, пересказ первой статьи или просьба уточнить детали. */
    private LlmResponse replyDraft(String user) {
        String subject = line(user, PromptBuilder.SUBJECT_LABEL);
        List<Article> articles = articles(user);
        StringBuilder text = new StringBuilder("Здравствуйте! По вашему обращению «").append(subject).append("» ");
        ObjectNode json = mapper.createObjectNode();
        var used = mapper.createArrayNode();
        if (articles.isEmpty()) {
            text.append("нам нужно немного больше информации. Уточните, пожалуйста, детали: что именно вы делали, ")
                    .append("какое сообщение об ошибке увидели и когда проблема появилась. ")
                    .append("После этого мы сразу продолжим работу.");
        } else {
            Article first = articles.getFirst();
            text.append("рекомендуем следующее. ").append(clip(first.excerpt(), 500))
                    .append(" Если это не помогло, ответьте на это сообщение — мы продолжим разбираться.");
            used.add(first.id());
        }
        json.put("text", text.toString());
        json.set("usedArticleIds", used);
        return new LlmResponse(json.toString(), MODEL, null, null);
    }

    /** Ответ — выдержка из первой (самой подходящей) статьи; без статей — совет создать обращение. */
    private LlmResponse selfService(String user) {
        List<Article> articles = articles(user);
        ObjectNode json = mapper.createObjectNode();
        var used = mapper.createArrayNode();
        if (articles.isEmpty()) {
            json.put("answer", "В базе знаний нет ответа на этот вопрос. Рекомендуем создать обращение.");
            json.put("confidence", 0.2);
            json.put("suggestCreateTicket", true);
        } else {
            Article first = articles.getFirst();
            json.put("answer", "По статье «" + first.title() + "»: " + clip(first.excerpt(), 600));
            json.put("confidence", 0.8);
            json.put("suggestCreateTicket", false);
            used.add(first.id());
        }
        json.set("usedArticleIds", used);
        return new LlmResponse(json.toString(), MODEL, null, null);
    }

    private record Article(long id, String title, String excerpt) {
    }

    private static final java.util.regex.Pattern ARTICLE_LINE =
            java.util.regex.Pattern.compile("^\\[(\\d+)] (.*?): (.*)$");

    private static List<Article> articles(String user) {
        int start = user.indexOf(PromptBuilder.ARTICLES_LABEL);
        if (start < 0) {
            return List.of();
        }
        List<Article> result = new java.util.ArrayList<>();
        for (String row : user.substring(start).split("\n")) {
            var matcher = ARTICLE_LINE.matcher(row.trim());
            if (matcher.matches()) {
                result.add(new Article(Long.parseLong(matcher.group(1)), matcher.group(2), matcher.group(3)));
            }
        }
        return result;
    }

    private static String line(String user, String label) {
        for (String row : user.split("\n")) {
            if (row.startsWith(label)) {
                return row.substring(label.length()).trim();
            }
        }
        return "";
    }

    private static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max).trim() + "…";
    }

    private LlmResponse classify(String user) {
        String text = normalize(user);

        String category = "GENERAL";
        int best = 0;
        int second = 0;
        for (Map.Entry<String, Map<String, Integer>> entry : DICTIONARY.entrySet()) {
            int score = 0;
            for (Map.Entry<String, Integer> stem : entry.getValue().entrySet()) {
                if (text.contains(stem.getKey())) {
                    score += stem.getValue();
                }
            }
            if (score > best) {
                second = best;
                best = score;
                category = entry.getKey();
            } else if (score > second) {
                second = score;
            }
        }
        boolean confident = best >= CONFIDENT_SCORE && best > second;

        ObjectNode json = mapper.createObjectNode();
        json.put("categoryCode", best == 0 ? "GENERAL" : category);
        json.put("priority", priority(text));
        json.put("sentiment", sentiment(text));
        json.put("summary", summary(user));
        json.put("confidence", confident ? CONFIDENT : WEAK);
        return new LlmResponse(json.toString(), MODEL, null, null);
    }

    @Override
    public String provider() {
        return "mock";
    }

    @Override
    public String model() {
        return MODEL;
    }

    private void pause() {
        if (latencyMs == 0) {
            return;
        }
        try {
            Thread.sleep(latencyMs);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LlmException("Ожидание ответа прервано");
        }
    }

    private static String priority(String text) {
        if (containsAny(text, CRITICAL_MARKERS)) {
            return "CRITICAL";
        }
        return containsAny(text, URGENT_MARKERS) ? "HIGH" : "MEDIUM";
    }

    private static String sentiment(String text) {
        if (containsAny(text, NEGATIVE_MARKERS)) {
            return "NEGATIVE";
        }
        return containsAny(text, POSITIVE_MARKERS) ? "POSITIVE" : "NEUTRAL";
    }

    /** Первое предложение описания, не длиннее 300 символов. */
    private static String summary(String user) {
        int start = user.indexOf(PromptBuilder.DESCRIPTION_LABEL);
        String description = (start < 0 ? user : user.substring(start + PromptBuilder.DESCRIPTION_LABEL.length())).trim();
        int end = description.length();
        for (int i = 0; i < description.length(); i++) {
            char symbol = description.charAt(i);
            if (symbol == '.' || symbol == '!' || symbol == '?' || symbol == '\n') {
                end = symbol == '\n' ? i : i + 1;
                break;
            }
        }
        String sentence = description.substring(0, end).trim();
        return sentence.length() <= SUMMARY_LIMIT ? sentence : sentence.substring(0, SUMMARY_LIMIT);
    }

    private static boolean containsAny(String text, List<String> markers) {
        return markers.stream().anyMatch(text::contains);
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    /** Основы слов по смыслу повторяют справочник {@code category_keywords} ticket-service. */
    private static Map<String, Map<String, Integer>> dictionary() {
        Map<String, Map<String, Integer>> result = new LinkedHashMap<>();
        result.put("ACCESS", stems("парол", 3, "логин", 2, "доступ", 2, "учетн", 2, "заблокир", 3,
                "вход", 1, "двухфактор", 3, "сброс", 2, "авториз", 2, "учетк", 2));
        result.put("NETWORK", stems("vpn", 3, "интернет", 2, "wi-fi", 3, "wifi", 3, "сеть", 2,
                "медленн", 2, "маршрут", 1, "dns", 2, "сетев", 2));
        result.put("EMAIL", stems("почт", 3, "письм", 2, "outlook", 2, "спам", 1, "вложен", 1,
                "smtp", 3, "imap", 2, "не приход", 3));
        result.put("HARDWARE", stems("принтер", 3, "картридж", 3, "ноутбук", 2, "монитор", 2,
                "клавиатур", 1, "мыш", 1, "компьютер", 2, "оборудован", 2));
        result.put("SOFTWARE", stems("программ", 2, "установ", 3, "лиценз", 2, "офис", 2,
                "обновлен", 2, "приложен", 2, "ошибк", 1, "windows", 1));
        result.put("BILLING", stems("счет", 3, "оплат", 3, "акт", 3, "сверк", 2, "инвойс", 2,
                "платеж", 2, "биллинг", 3));
        result.put("OUTAGE", stems("авар", 3, "недоступ", 3, "не работает у всех", 3, "простой", 2,
                "массово", 2, "сбой", 2, "паден", 2));
        result.put("GENERAL", stems("консультац", 2, "вопрос", 1, "подскаж", 1, "помогите", 1,
                "прочее", 2, "как ", 1));
        return result;
    }

    private static Map<String, Integer> stems(Object... pairs) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            result.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return result;
    }
}
