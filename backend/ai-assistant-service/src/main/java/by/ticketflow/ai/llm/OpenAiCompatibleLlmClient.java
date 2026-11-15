package by.ticketflow.ai.llm;

import by.ticketflow.ai.config.AiProperties;
import by.ticketflow.ai.prompt.LlmTask;
import by.ticketflow.ai.prompt.Prompt;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;

/**
 * Адаптер OpenAI-совместимого API (OpenRouter, Groq, локальная Ollama): {@code POST /chat/completions}.
 *
 * <p>Повторяет запрос на 429, 5xx и сетевые ошибки (включая таймаут) с удвоением паузы.
 * Ключ, тела запросов и тела ответов не логируются.</p>
 */
@Slf4j
public class OpenAiCompatibleLlmClient implements LlmClient {

    private final RestClient restClient;
    private final AiProperties.Llm properties;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public OpenAiCompatibleLlmClient(RestClient restClient, AiProperties.Llm properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    @Override
    public LlmResponse complete(Prompt prompt) {
        String body = requestBody(prompt);
        int attempts = properties.maxRetries() + 1;
        Duration pause = properties.retryBackoff();
        LlmException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            long started = System.nanoTime();
            try {
                String response = restClient.post()
                        .uri("/chat/completions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.apiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(String.class);
                log.info("LLM request completed: model {}, attempt {}, {} ms",
                        properties.model(), attempt, elapsedMs(started));
                return parse(response);
            } catch (RestClientResponseException exception) {
                int status = exception.getStatusCode().value();
                last = new LlmException("LLM ответил HTTP " + status);
                log.warn("LLM request failed: HTTP {}, attempt {} of {}, {} ms", status, attempt, attempts, elapsedMs(started));
                if (status != 429 && status < 500) {
                    throw last;
                }
            } catch (ResourceAccessException exception) {
                last = new LlmException("LLM недоступен: сетевая ошибка или таймаут");
                log.warn("LLM request failed: {}, attempt {} of {}, {} ms",
                        exception.getClass().getSimpleName(), attempt, attempts, elapsedMs(started));
            }
            if (attempt < attempts) {
                sleep(pause);
                pause = pause.multipliedBy(2);
            }
        }
        throw last;
    }

    @Override
    public String provider() {
        return AiProperties.OPENROUTER;
    }

    @Override
    public String model() {
        return properties.model();
    }

    private String requestBody(Prompt prompt) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", properties.model());
        root.put("temperature", properties.temperature());
        root.put("max_tokens", prompt.task() == LlmTask.CLASSIFICATION ? properties.maxTokens() : properties.textMaxTokens());
        root.putObject("response_format").put("type", "json_object");
        var messages = root.putArray("messages");
        messages.addObject().put("role", "system").put("content", prompt.system());
        messages.addObject().put("role", "user").put("content", prompt.user());
        return root.toString();
    }

    private LlmResponse parse(String response) {
        JsonNode root;
        try {
            root = mapper.readTree(response == null ? "" : response);
        } catch (JacksonException exception) {
            throw new LlmException("LLM вернул ответ не в формате JSON");
        }
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        if (!content.isString()) {
            throw new LlmException("В ответе LLM нет текста сообщения");
        }
        JsonNode usage = root.path("usage");
        return new LlmResponse(
                content.asString(),
                root.path("model").isString() ? root.path("model").asString() : properties.model(),
                tokens(usage.path("prompt_tokens")),
                tokens(usage.path("completion_tokens")));
    }

    private static Integer tokens(JsonNode node) {
        return node.isNumber() ? node.asInt() : null;
    }

    private static long elapsedMs(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000;
    }

    private static void sleep(Duration pause) {
        try {
            Thread.sleep(pause.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LlmException("Ожидание повтора прервано");
        }
    }
}
