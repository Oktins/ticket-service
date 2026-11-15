package by.ticketflow.ai.messaging;

import by.ticketflow.ai.classification.ClassificationService;
import by.ticketflow.ai.config.MessagingProperties;
import by.ticketflow.contracts.AiAnalysisCompleted;
import by.ticketflow.contracts.AiAnalysisRequested;
import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.EventFormatException;
import by.ticketflow.contracts.EventJson;
import by.ticketflow.contracts.EventTypes;
import by.ticketflow.contracts.Topics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

/**
 * Потребитель запросов на анализ: получает {@code AiAnalysisRequested}, классифицирует
 * и публикует {@code AiAnalysisCompleted} с тем же ключом (id обращения).
 *
 * <p>Ошибка LLM — это результат со статусом FAILED, а не повтор и не DLT. В DLT уходят только
 * сообщения, которые нельзя разобрать или в которых нет обязательных полей.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiAnalysisListener {

    public static final String GROUP = "ai-assistant";

    private final ClassificationService classificationService;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final MessagingProperties properties;

    @KafkaListener(topics = Topics.AI_ANALYSIS_REQUESTED, groupId = GROUP)
    public void onRequested(String message) throws Exception {
        EventEnvelope<AiAnalysisRequested> envelope = EventJson.read(message, AiAnalysisRequested.class);
        AiAnalysisRequested request = envelope.payload();
        validate(request);
        MDC.put("ticketNumber", request.number());
        try {
            log.info("AI analysis requested for ticket {}, event {}", request.number(), envelope.eventId());
            AiAnalysisCompleted result = classificationService.classify(envelope.eventId(), request);
            EventEnvelope<AiAnalysisCompleted> reply =
                    EventEnvelope.of(EventTypes.AI_ANALYSIS_COMPLETED, Instant.now(), result);
            kafkaTemplate.send(Topics.AI_ANALYSIS_COMPLETED, Long.toString(request.ticketId()), EventJson.write(reply))
                    .get(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
            log.info("AI analysis for ticket {} published with status {}", request.number(), result.status());
        } finally {
            MDC.remove("ticketNumber");
        }
    }

    private static void validate(AiAnalysisRequested request) {
        if (request.ticketId() == null
                || request.subject() == null
                || request.description() == null
                || request.categories() == null
                || request.categories().isEmpty()) {
            throw new EventFormatException("В запросе на анализ нет обязательных полей");
        }
    }
}
