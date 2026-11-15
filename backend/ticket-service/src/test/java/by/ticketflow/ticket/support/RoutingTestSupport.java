package by.ticketflow.ticket.support;

import by.ticketflow.contracts.AiAnalysisCompleted;
import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.EventJson;
import by.ticketflow.contracts.EventTypes;
import by.ticketflow.contracts.Topics;
import by.ticketflow.ticket.admin.api.CatalogDtos.CategoryRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.KeywordItem;
import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.admin.domain.SupportGroup;
import by.ticketflow.ticket.assistant.infrastructure.AiSuggestionRepository;
import by.ticketflow.ticket.notification.infrastructure.NotificationRepository;
import by.ticketflow.ticket.outbox.infrastructure.OutboxEventRepository;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.infrastructure.TicketHistoryRepository;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import com.jayway.jsonpath.JsonPath;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Общие шаги тестов маршрутизации. Каждый тест работает в своей группе и своей категории
 * с уникальным ключевым словом, поэтому агенты и обращения других тестов на выбор не влияют.
 */
public abstract class RoutingTestSupport extends IntegrationTestBase {

    protected static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    protected CatalogAdminService catalog;
    @Autowired
    protected SettingsService settings;
    @Autowired
    protected KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    protected TicketRepository ticketRepository;
    @Autowired
    protected TicketHistoryRepository historyRepository;
    @Autowired
    protected OutboxEventRepository outboxRepository;
    @Autowired
    protected AiSuggestionRepository suggestionRepository;
    @Autowired
    protected NotificationRepository notificationRepository;

    /** Группа, категория с ключевым словом и клиент одного теста. */
    protected record Scope(SupportGroup group, Long categoryId, String keyword) {
    }

    protected Scope newScope() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        SupportGroup group = new SupportGroup();
        group.setName("Тестовая группа " + suffix);
        group.setActive(true);
        group = groupRepository.save(group);
        String code = "T" + suffix.toUpperCase().replace('-', '_');
        Long categoryId = catalog.createCategory(new CategoryRequest(
                code, "Тестовая категория " + suffix, "Категория интеграционного теста.", group.getId(), true)).id();
        String keyword = "зюйдвест" + suffix;
        catalog.replaceKeywords(categoryId, List.of(new KeywordItem(keyword, (short) 5)));
        return new Scope(group, categoryId, keyword);
    }

    protected long createTicket(String token, String subject, String description, Long categoryId) throws Exception {
        String body = mockMvc.perform(post("/api/v1/tickets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"%s","description":"%s","categoryId":%s}
                                """.formatted(subject, description, categoryId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.ticket.id")).longValue();
    }

    protected Ticket ticket(long id) {
        return ticketRepository.findDetailedById(id).orElseThrow();
    }

    protected UUID sendAiResult(AiAnalysisCompleted payload) throws Exception {
        EventEnvelope<AiAnalysisCompleted> envelope =
                EventEnvelope.of(EventTypes.AI_ANALYSIS_COMPLETED, MutableClock.INSTANCE.instant(), payload);
        send(envelope);
        return envelope.eventId();
    }

    protected void send(EventEnvelope<AiAnalysisCompleted> envelope) throws Exception {
        kafkaTemplate.send(Topics.AI_ANALYSIS_COMPLETED, Long.toString(envelope.payload().ticketId()), EventJson.write(envelope))
                .get(10, TimeUnit.SECONDS);
    }

    protected static AiAnalysisCompleted success(long ticketId, Long categoryId, String priority, double confidence) {
        return new AiAnalysisCompleted(
                UUID.randomUUID(), ticketId, AiAnalysisCompleted.SUCCESS, categoryId, priority, "NEGATIVE",
                "Краткое содержание обращения", confidence, "mock", "mock-keywords-v1", 412L, 120, 30, null);
    }

    protected static AiAnalysisCompleted failed(long ticketId) {
        return new AiAnalysisCompleted(
                UUID.randomUUID(), ticketId, AiAnalysisCompleted.FAILED, null, null, null, null, null,
                "openrouter", "test/model", 30_000L, null, null, "LLM ответил HTTP 503");
    }

    protected void awaitAssigned(long ticketId) {
        await().atMost(WAIT).untilAsserted(() ->
                org.assertj.core.api.Assertions.assertThat(ticket(ticketId).getAssignee()).isNotNull());
    }

    protected static KafkaConsumer<String, String> consumer() {
        return new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
    }
}
