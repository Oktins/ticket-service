package by.ticketflow.ai;

import by.ticketflow.contracts.AiAnalysisCompleted;
import by.ticketflow.contracts.AiAnalysisRequested;
import by.ticketflow.contracts.AiAnalysisRequested.CategoryRef;
import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.EventJson;
import by.ticketflow.contracts.EventTypes;
import by.ticketflow.contracts.Topics;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.notContaining;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Kafka → ai-assistant-service → WireMock вместо OpenRouter → Kafka.
 */
@SpringBootTest
@ActiveProfiles("test")
class ClassificationIT {

    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.2");
    private static final WireMockServer LLM = new WireMockServer(WireMockConfiguration.options().dynamicPort());
    private static final String COMPLETIONS = "/v1/chat/completions";

    private static final List<CategoryRef> CATEGORIES = List.of(
            new CategoryRef(1L, "ACCESS", "Доступ и учётные записи", "Вход, пароль, блокировка."),
            new CategoryRef(2L, "NETWORK", "Сеть и интернет", "VPN, Wi-Fi, DNS."),
            new CategoryRef(8L, "GENERAL", "Консультация и прочее", null));

    static {
        KAFKA.start();
        LLM.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("ticketflow.ai.provider", () -> "openrouter");
        registry.add("ticketflow.ai.llm.base-url", () -> LLM.baseUrl() + "/v1");
        registry.add("ticketflow.ai.llm.api-key", () -> "test-llm-key");
        registry.add("ticketflow.ai.llm.model", () -> "test/model");
        registry.add("ticketflow.ai.llm.retry-backoff", () -> "20ms");
        registry.add("ticketflow.ai.llm.read-timeout", () -> "3s");
    }

    @AfterAll
    static void stopLlm() {
        LLM.stop();
    }

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private MeterRegistry meters;

    @BeforeEach
    void resetLlm() {
        LLM.resetAll();
    }

    @Test
    @DisplayName("Валидный ответ модели: SUCCESS со всеми полями и токенами из usage")
    void validResponse_publishesSuccess() throws Exception {
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).willReturn(completion(
                "{\\\"categoryCode\\\":\\\"NETWORK\\\",\\\"priority\\\":\\\"HIGH\\\",\\\"sentiment\\\":\\\"NEGATIVE\\\","
                        + "\\\"summary\\\":\\\"Не подключается VPN\\\",\\\"confidence\\\":0.91}",
                120, 35)));
        double tokensBefore = tokens("prompt");

        UUID requestId = request(101L, "Не работает VPN", "Срочно нужен VPN, второй день не подключается.");
        EventEnvelope<AiAnalysisCompleted> envelope = awaitResult(requestId);
        AiAnalysisCompleted result = envelope.payload();

        assertThat(envelope.eventType()).isEqualTo(EventTypes.AI_ANALYSIS_COMPLETED);
        assertThat(envelope.eventId()).isNotEqualTo(requestId);
        assertThat(result.status()).isEqualTo(AiAnalysisCompleted.SUCCESS);
        assertThat(result.ticketId()).isEqualTo(101L);
        assertThat(result.categoryId()).isEqualTo(2L);
        assertThat(result.priority()).isEqualTo("HIGH");
        assertThat(result.sentiment()).isEqualTo("NEGATIVE");
        assertThat(result.summary()).isEqualTo("Не подключается VPN");
        assertThat(result.confidence()).isEqualTo(0.91);
        assertThat(result.provider()).isEqualTo("openrouter");
        assertThat(result.model()).isEqualTo("test/model-2026");
        assertThat(result.latencyMs()).isNotNegative();
        assertThat(result.promptTokens()).isEqualTo(120);
        assertThat(result.completionTokens()).isEqualTo(35);
        assertThat(result.errorMessage()).isNull();
        assertThat(tokens("prompt") - tokensBefore).isEqualTo(120.0);

        LLM.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
                .withHeader("Authorization", equalTo("Bearer test-llm-key"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("test/model")))
                .withRequestBody(matchingJsonPath("$.temperature", equalTo("0.1")))
                .withRequestBody(matchingJsonPath("$.response_format.type", equalTo("json_object")))
                .withRequestBody(matchingJsonPath("$.messages[0].role", equalTo("system")))
                .withRequestBody(matchingJsonPath("$.messages[0].content", containing("NETWORK — Сеть и интернет")))
                .withRequestBody(matchingJsonPath("$.messages[1].content", containing("Не работает VPN"))));
    }

    @Test
    @DisplayName("E-mail и телефон из описания не попадают в запрос к модели")
    void personalData_isMaskedBeforeLlm() throws Exception {
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).willReturn(completion(
                "{\\\"categoryCode\\\":\\\"ACCESS\\\",\\\"priority\\\":\\\"MEDIUM\\\",\\\"sentiment\\\":\\\"NEUTRAL\\\","
                        + "\\\"summary\\\":\\\"Сброс пароля\\\",\\\"confidence\\\":0.8}",
                90, 20)));

        UUID requestId = request(102L, "Сброс пароля для petrova@example.by",
                "Сбросьте пароль, логин petrova@example.by, перезвоните на +375 29 765-43-21 или 8029 1112233.");
        AiAnalysisCompleted result = awaitResult(requestId).payload();

        assertThat(result.status()).isEqualTo(AiAnalysisCompleted.SUCCESS);
        LLM.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
                .withRequestBody(notContaining("petrova@example.by"))
                .withRequestBody(notContaining("765-43-21"))
                .withRequestBody(notContaining("1112233"))
                .withRequestBody(containing("[EMAIL]"))
                .withRequestBody(containing("[PHONE]")));
    }

    @Test
    @DisplayName("HTTP 500, затем 200: успех после повтора")
    void serverError_thenSuccess_retries() throws Exception {
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).inScenario("retry")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(500).withBody("{\"error\":\"overloaded\"}"))
                .willSetStateTo("recovered"));
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).inScenario("retry")
                .whenScenarioStateIs("recovered")
                .willReturn(completion(
                        "{\\\"categoryCode\\\":\\\"GENERAL\\\",\\\"priority\\\":\\\"LOW\\\",\\\"sentiment\\\":\\\"POSITIVE\\\","
                                + "\\\"summary\\\":\\\"Вопрос о графике\\\",\\\"confidence\\\":0.7}",
                        50, 10)));

        UUID requestId = request(103L, "Вопрос", "Подскажите, пожалуйста, график работы поддержки.");
        AiAnalysisCompleted result = awaitResult(requestId).payload();

        assertThat(result.status()).isEqualTo(AiAnalysisCompleted.SUCCESS);
        assertThat(result.categoryId()).isEqualTo(8L);
        LLM.verify(2, postRequestedFor(urlEqualTo(COMPLETIONS)));
    }

    @Test
    @DisplayName("Модель дважды вернула мусор: FAILED без ПДн в тексте ошибки")
    void garbageTwice_publishesFailed() throws Exception {
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).willReturn(completion("Извините, я не могу ответить.", 40, 8)));

        UUID requestId = request(104L, "Непонятное", "Письмо от secret@example.by с непонятным текстом.");
        AiAnalysisCompleted result = awaitResult(requestId).payload();

        assertThat(result.status()).isEqualTo(AiAnalysisCompleted.FAILED);
        assertThat(result.categoryId()).isNull();
        assertThat(result.confidence()).isNull();
        assertThat(result.errorMessage()).isEqualTo("Ответ модели не прошёл проверку: В ответе нет JSON-объекта");
        assertThat(result.promptTokens()).isEqualTo(80);
        assertThat(result.provider()).isEqualTo("openrouter");
        LLM.verify(2, postRequestedFor(urlEqualTo(COMPLETIONS)));
    }

    @Test
    @DisplayName("Модель недоступна после всех повторов: FAILED")
    void unavailable_publishesFailed() throws Exception {
        LLM.stubFor(post(urlEqualTo(COMPLETIONS)).willReturn(aResponse().withStatus(503)));

        UUID requestId = request(105L, "Принтер", "Принтер на третьем этаже не печатает.");
        AiAnalysisCompleted result = awaitResult(requestId).payload();

        assertThat(result.status()).isEqualTo(AiAnalysisCompleted.FAILED);
        assertThat(result.errorMessage()).isEqualTo("LLM ответил HTTP 503");
        LLM.verify(3, postRequestedFor(urlEqualTo(COMPLETIONS)));
    }

    @Test
    @DisplayName("Сообщение, которое нельзя разобрать, уходит в DLT без обращения к модели")
    void poisonMessage_goesToDeadLetterTopic() throws Exception {
        String poison = "poison-" + UUID.randomUUID();
        kafkaTemplate.send(Topics.AI_ANALYSIS_REQUESTED, "0", poison).get(10, TimeUnit.SECONDS);

        try (KafkaConsumer<String, String> consumer = consumer()) {
            consumer.subscribe(List.of(Topics.AI_ANALYSIS_REQUESTED_DLT));
            List<String> seen = new ArrayList<>();
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
                consumer.poll(Duration.ofMillis(200)).forEach(record -> seen.add(record.value()));
                assertThat(seen).contains(poison);
            });
        }
        assertThat(LLM.getAllServeEvents()).isEmpty();
    }

    private UUID request(long ticketId, String subject, String description) throws Exception {
        AiAnalysisRequested payload = new AiAnalysisRequested(
                ticketId, "TF-%06d".formatted(ticketId), subject, description, CATEGORIES,
                List.of("LOW", "MEDIUM", "HIGH", "CRITICAL"));
        EventEnvelope<AiAnalysisRequested> envelope =
                EventEnvelope.of(EventTypes.AI_ANALYSIS_REQUESTED, Instant.now(), payload);
        kafkaTemplate.send(Topics.AI_ANALYSIS_REQUESTED, Long.toString(ticketId), EventJson.write(envelope))
                .get(10, TimeUnit.SECONDS);
        return envelope.eventId();
    }

    private EventEnvelope<AiAnalysisCompleted> awaitResult(UUID requestEventId) {
        try (KafkaConsumer<String, String> consumer = consumer()) {
            consumer.subscribe(List.of(Topics.AI_ANALYSIS_COMPLETED));
            List<EventEnvelope<AiAnalysisCompleted>> found = new ArrayList<>();
            await().atMost(Duration.ofSeconds(30)).until(() -> {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
                    EventEnvelope<AiAnalysisCompleted> envelope = EventJson.read(record.value(), AiAnalysisCompleted.class);
                    if (requestEventId.equals(envelope.payload().requestEventId())) {
                        assertThat(record.key()).isEqualTo(Long.toString(envelope.payload().ticketId()));
                        found.add(envelope);
                    }
                }
                return !found.isEmpty();
            });
            return found.getFirst();
        }
    }

    private static KafkaConsumer<String, String> consumer() {
        return new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
    }

    private double tokens(String kind) {
        var counter = meters.find("ai.tokens").tag("kind", kind).counter();
        return counter == null ? 0.0 : counter.count();
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder completion(
            String escapedContent, int promptTokens, int completionTokens) {
        return aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody("""
                        {"id":"gen-1","model":"test/model-2026",
                         "choices":[{"index":0,"message":{"role":"assistant","content":"%s"},"finish_reason":"stop"}],
                         "usage":{"prompt_tokens":%d,"completion_tokens":%d,"total_tokens":%d}}
                        """.formatted(escapedContent, promptTokens, completionTokens, promptTokens + completionTokens));
    }
}
