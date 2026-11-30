package by.ticketflow.ai;

import by.ticketflow.ai.classification.LlmResponseParser;
import by.ticketflow.ai.config.AiProperties;
import by.ticketflow.ai.llm.LlmClient;
import by.ticketflow.ai.llm.MockLlmClient;
import by.ticketflow.ai.llm.OpenAiCompatibleLlmClient;
import by.ticketflow.ai.pii.PiiMasker;
import by.ticketflow.ai.prompt.PromptBuilder;
import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class LlmClassificationEvalTest {

    private static final List<CategoryRef> CATEGORIES = List.of(
            new CategoryRef(1L, "ACCESS", "Доступ и учётные записи", "Вход, пароль и права"),
            new CategoryRef(2L, "NETWORK", "Сеть и интернет", "Подключение, VPN, DNS и Wi-Fi"),
            new CategoryRef(3L, "EMAIL", "Электронная почта", "Отправка и получение писем"),
            new CategoryRef(4L, "HARDWARE", "Оборудование", "Рабочие станции и периферия"),
            new CategoryRef(5L, "SOFTWARE", "Программное обеспечение", "Установка, обновления и лицензии"),
            new CategoryRef(6L, "BILLING", "Биллинг и оплата", "Счета, акты и платежи"),
            new CategoryRef(7L, "OUTAGE", "Недоступность сервиса", "Массовые отказы сервисов"),
            new CategoryRef(8L, "GENERAL", "Консультация и прочее", "Общие организационные вопросы"));

    @Test
    void compareCategoryAndPriorityOnControlSet() throws Exception {
        StringBuilder text = new StringBuilder("# Контрольная оценка классификации\n");
        evaluate(new MockLlmClient(0), text);
        String key = System.getenv("LLM_API_KEY");
        if (Boolean.getBoolean("ticketflow.eval.live") && key != null && !key.isBlank()) {
            String url = System.getenv().getOrDefault("LLM_BASE_URL", "https://openrouter.ai/api/v1");
            String model = System.getenv().getOrDefault("LLM_MODEL", "openai/gpt-4o-mini");
            var config = new AiProperties.Llm(url, key, model, 400, 1200, 0.1,
                    Duration.ofSeconds(5), Duration.ofSeconds(30), 1, Duration.ofSeconds(1));
            var factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(config.connectTimeout());
            factory.setReadTimeout(config.readTimeout());
            evaluate(new OpenAiCompatibleLlmClient(RestClient.builder().baseUrl(url).requestFactory(factory).build(), config), text);
        } else {
            text.append("\nOpenRouter: живой прогон запускается с LLM_API_KEY и флагом ticketflow.eval.live.\n");
        }
        Files.writeString(Path.of("target/results-llm.md"), text);
    }

    private static void evaluate(LlmClient llm, StringBuilder out) throws Exception {
        var cases = JsonMapper.shared().readTree(Path.of("../../docs/eval/control-set.json").toFile());
        assertThat(cases.size()).isEqualTo(48);
        var parser = new LlmResponseParser();
        var masker = new PiiMasker();
        var durations = new ArrayList<Double>();
        var confusion = new TreeMap<String, Map<String, Integer>>();
        int category = 0;
        int priority = 0;
        long tokens = 0;
        for (var entry : cases) {
            String expected = entry.path("category").asText();
            String actual = "FAILED";
            long started = System.nanoTime();
            try {
                var prompt = PromptBuilder.classification().categories(CATEGORIES)
                        .subject(masker.mask(entry.path("subject").asText()))
                        .description(masker.mask(entry.path("description").asText())).build();
                var response = llm.complete(prompt);
                var result = parser.parse(response.content(), CATEGORIES);
                actual = result.categoryCode();
                category += expected.equals(actual) ? 1 : 0;
                priority += entry.path("priority").asText().equals(result.priority()) ? 1 : 0;
                tokens += (response.promptTokens() == null ? 0 : response.promptTokens())
                        + (response.completionTokens() == null ? 0 : response.completionTokens());
            } catch (by.ticketflow.ai.llm.LlmException | by.ticketflow.ai.classification.LlmResponseValidationException ignored) {
                // Ошибка провайдера или формата ответа входит в матрицу как FAILED.
            }
            durations.add((System.nanoTime() - started) / 1_000_000.0);
            confusion.computeIfAbsent(expected, ignored -> new TreeMap<>()).merge(actual, 1, Integer::sum);
        }
        durations.sort(Double::compareTo);
        out.append("\n## ").append(llm.model()).append("\n\n")
                .append("- Категория: ").append(category).append(" / 48\n")
                .append("- Приоритет: ").append(priority).append(" / 48\n")
                .append(String.format(Locale.ROOT, "- Среднее: %.2f мс, p95: %.2f мс%n",
                        durations.stream().mapToDouble(Double::doubleValue).average().orElse(0),
                        durations.get((int) Math.ceil(durations.size() * 0.95) - 1)))
                .append("- Токены: ").append(tokens == 0 ? "нет данных" : tokens).append("\n\n")
                .append("| Эталон | Результаты |\n|---|---|\n");
        confusion.forEach((expected, actual) -> out.append("| ").append(expected).append(" | ").append(actual).append(" |\n"));
    }
}
