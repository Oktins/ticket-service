package by.ticketflow.ticket.messaging;

import by.ticketflow.contracts.Topics;
import by.ticketflow.ticket.common.config.KafkaConfig;
import by.ticketflow.ticket.support.RoutingTestSupport;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class DeadLetterIT extends RoutingTestSupport {

    @Autowired
    private MeterRegistry meters;

    @Test
    @DisplayName("«Ядовитое» сообщение в ticket.ai-analysis.completed уходит в DLT, счётчик растёт")
    void poisonMessage_goesToDeadLetterTopic() throws Exception {
        double before = dltCount(Topics.AI_ANALYSIS_COMPLETED);
        String poison = "{\"eventId\":\"not-a-uuid\",\"poison\":\"" + UUID.randomUUID() + "\"}";

        kafkaTemplate.send(Topics.AI_ANALYSIS_COMPLETED, "0", poison).get(10, TimeUnit.SECONDS);

        try (KafkaConsumer<String, String> consumer = consumer()) {
            consumer.subscribe(List.of(Topics.AI_ANALYSIS_COMPLETED_DLT));
            List<String> seen = new ArrayList<>();
            await().atMost(WAIT).untilAsserted(() -> {
                consumer.poll(Duration.ofMillis(200)).forEach(record -> seen.add(record.value()));
                assertThat(seen).contains(poison);
            });
        }
        assertThat(dltCount(Topics.AI_ANALYSIS_COMPLETED) - before).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Результат по несуществующему обращению уходит в DLT без повторов")
    void unknownTicket_goesToDeadLetterTopic() throws Exception {
        double before = dltCount(Topics.AI_ANALYSIS_COMPLETED);

        sendAiResult(failed(9_999_999L));

        await().atMost(WAIT).untilAsserted(() ->
                assertThat(dltCount(Topics.AI_ANALYSIS_COMPLETED) - before).isEqualTo(1.0));
    }

    private double dltCount(String topic) {
        var counter = meters.find(KafkaConfig.DLT_COUNTER).tag("topic", topic).counter();
        return counter == null ? 0.0 : counter.count();
    }
}
