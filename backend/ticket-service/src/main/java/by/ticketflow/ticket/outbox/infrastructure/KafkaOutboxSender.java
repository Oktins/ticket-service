package by.ticketflow.ticket.outbox.infrastructure;

import by.ticketflow.ticket.common.config.MessagingProperties;
import by.ticketflow.ticket.outbox.application.OutboxSender;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Синхронная отправка в Kafka: ждём подтверждения брокера ({@code acks=all}).
 * Единственное место в ticket-service, где бизнес-события уходят в {@link KafkaTemplate}.
 */
@Component
@RequiredArgsConstructor
public class KafkaOutboxSender implements OutboxSender {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final MessagingProperties properties;

    @Override
    public void send(String topic, String key, String payload) throws Exception {
        kafkaTemplate.send(topic, key, payload).get(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
    }
}
