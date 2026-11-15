package by.ticketflow.ticket.assistant.infrastructure;

import by.ticketflow.contracts.AiAnalysisCompleted;
import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.EventJson;
import by.ticketflow.contracts.Topics;
import by.ticketflow.ticket.assistant.application.AiAnalysisResultService;
import by.ticketflow.ticket.common.support.OptimisticRetry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Потребитель результатов ИИ-анализа (группа {@code ticket-routing}).
 * Сообщение, которое нельзя разобрать, уходит в DLT без повторов.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiAnalysisCompletedListener {

    public static final String GROUP = "ticket-routing";

    private final AiAnalysisResultService resultService;

    @KafkaListener(topics = Topics.AI_ANALYSIS_COMPLETED, groupId = GROUP)
    public void onCompleted(String message) {
        EventEnvelope<AiAnalysisCompleted> envelope = EventJson.read(message, AiAnalysisCompleted.class);
        log.info("AI analysis result {} received for ticket id {} with status {}",
                envelope.eventId(), envelope.payload().ticketId(), envelope.payload().status());
        OptimisticRetry.once(() -> resultService.handle(envelope));
    }
}
