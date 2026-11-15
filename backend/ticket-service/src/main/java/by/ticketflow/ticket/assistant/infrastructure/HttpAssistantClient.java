package by.ticketflow.ticket.assistant.infrastructure;

import by.ticketflow.contracts.ReplyDraftRequest;
import by.ticketflow.contracts.ReplyDraftResponse;
import by.ticketflow.contracts.SelfServiceRequest;
import by.ticketflow.contracts.SelfServiceResponse;
import by.ticketflow.ticket.assistant.application.AssistantClient;
import by.ticketflow.ticket.assistant.application.AssistantProperties;
import by.ticketflow.ticket.common.exception.AiUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

/**
 * Адаптер ai-assistant-service на {@link RestClient} (паттерн Adapter).
 *
 * <p>Повторяет запрос только на сетевые ошибки и ответы 5xx, с паузами 1 → 2 с. Клиент собран
 * из автоконфигурированного {@code RestClient.Builder}, поэтому заголовки трассировки
 * передаются в ИИ-сервис. Тела запросов и ответов не логируются.</p>
 */
@Slf4j
@Component
public class HttpAssistantClient implements AssistantClient {

    public static final String API_KEY_HEADER = "X-Internal-Api-Key";
    private static final String UNAVAILABLE = "ИИ-ассистент недоступен, ответьте вручную";

    private final RestClient restClient;
    private final RestClient healthClient;
    private final AssistantProperties properties;

    public HttpAssistantClient(RestClient.Builder builder, AssistantProperties properties) {
        this.properties = properties;
        String baseUrl = properties.baseUrl().endsWith("/")
                ? properties.baseUrl().substring(0, properties.baseUrl().length() - 1)
                : properties.baseUrl();
        this.restClient = builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(factory(properties.connectTimeout(), properties.readTimeout()))
                .defaultHeader(API_KEY_HEADER, properties.apiKey())
                .build();
        this.healthClient = builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(factory(properties.healthTimeout(), properties.healthTimeout()))
                .build();
    }

    @Override
    public ReplyDraftResponse replyDraft(ReplyDraftRequest request) {
        return post("/internal/v1/ai/reply-draft", request, ReplyDraftResponse.class);
    }

    @Override
    public SelfServiceResponse selfService(SelfServiceRequest request) {
        return post("/internal/v1/ai/self-service", request, SelfServiceResponse.class);
    }

    @Override
    public boolean available() {
        try {
            healthClient.get().uri("/actuator/health").retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException exception) {
            return false;
        }
    }

    private <T> T post(String path, Object body, Class<T> responseType) {
        int attempts = properties.maxRetries() + 1;
        Duration pause = properties.retryBackoff();
        for (int attempt = 1; attempt <= attempts; attempt++) {
            long started = System.nanoTime();
            try {
                T response = restClient.post()
                        .uri(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(responseType);
                if (response == null) {
                    throw new AiUnavailableException(UNAVAILABLE);
                }
                log.info("AI service {} answered in {} ms, attempt {}", path, elapsedMs(started), attempt);
                return response;
            } catch (RestClientResponseException exception) {
                int status = exception.getStatusCode().value();
                log.warn("AI service {} answered HTTP {}, attempt {} of {}, {} ms",
                        path, status, attempt, attempts, elapsedMs(started));
                if (status < 500) {
                    // Ошибка запроса или ключа: повтор не поможет.
                    throw new AiUnavailableException(UNAVAILABLE);
                }
            } catch (RestClientException exception) {
                // Сеть, таймаут соединения или чтения, оборванный ответ.
                log.warn("AI service {} is unreachable ({}), attempt {} of {}, {} ms",
                        path, rootName(exception), attempt, attempts, elapsedMs(started));
            }
            if (attempt < attempts) {
                sleep(pause);
                pause = pause.multipliedBy(2);
            }
        }
        throw new AiUnavailableException(UNAVAILABLE);
    }

    private static SimpleClientHttpRequestFactory factory(Duration connect, Duration read) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connect);
        factory.setReadTimeout(read);
        return factory;
    }

    private static long elapsedMs(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000;
    }

    private static String rootName(Throwable exception) {
        Throwable root = exception;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName();
    }

    private static void sleep(Duration pause) {
        try {
            Thread.sleep(pause.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AiUnavailableException(UNAVAILABLE);
        }
    }
}
