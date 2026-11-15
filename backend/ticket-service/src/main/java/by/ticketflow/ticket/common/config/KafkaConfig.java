package by.ticketflow.ticket.common.config;

import by.ticketflow.contracts.EventFormatException;
import by.ticketflow.contracts.Topics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.kafka.support.ProducerListener;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Топики и обработка ошибок потребителей Kafka (SPEC §7.4).
 */
@Slf4j
@Configuration
public class KafkaConfig {

    public static final String DLT_COUNTER = "kafka.dlt.messages";

    private static final int PARTITIONS = 3;
    private static final int REPLICAS = 1;

    @Bean
    public KafkaAdmin.NewTopics ticketflowTopics() {
        return new KafkaAdmin.NewTopics(
                topic(Topics.AI_ANALYSIS_REQUESTED),
                topic(Topics.AI_ANALYSIS_COMPLETED),
                topic(Topics.TICKET_EVENTS),
                topic(Topics.AI_ANALYSIS_REQUESTED_DLT),
                topic(Topics.AI_ANALYSIS_COMPLETED_DLT),
                topic(Topics.TICKET_EVENTS_DLT));
    }

    /**
     * Три повтора с паузами 1 → 2 → 4 с, затем сообщение уходит в {@code <topic>.DLT}.
     * Ошибки формата и десериализации не повторяются.
     */
    /** Ошибки отправки логируются без содержимого сообщений: в них могут быть тексты обращений. */
    @Bean
    public ProducerListener<Object, Object> producerListener() {
        LoggingProducerListener<Object, Object> listener = new LoggingProducerListener<>();
        listener.setIncludeContents(false);
        return listener;
    }

    @Bean
    public CommonErrorHandler kafkaErrorHandler(
            KafkaOperations<String, String> template,
            MessagingProperties properties,
            MeterRegistry meters) {
        DeadLetterPublishingRecoverer publisher = new DeadLetterPublishingRecoverer(
                template,
                (record, exception) -> new TopicPartition(Topics.dlt(record.topic()), record.partition()));
        ConsumerRecordRecoverer recoverer = (record, exception) -> {
            Counter.builder(DLT_COUNTER)
                    .description("Сообщения, отправленные в dead letter topic")
                    .tag("topic", record.topic())
                    .register(meters)
                    .increment();
            log.error("Kafka message from {} partition {} offset {} moved to DLT: {}",
                    record.topic(), record.partition(), record.offset(), rootMessage(exception));
            publisher.accept(record, exception);
        };
        ExponentialBackOff backOff = new ExponentialBackOff(
                properties.retryInitialInterval().toMillis(), properties.retryMultiplier());
        backOff.setMaxAttempts(properties.retryMaxAttempts());
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(EventFormatException.class, DeserializationException.class);
        handler.setRetryListeners((record, exception, attempt) ->
                log.warn("Kafka message from {} offset {} failed, delivery attempt {}: {}",
                        record.topic(), record.offset(), attempt, rootMessage(exception)));
        return handler;
    }

    private static org.apache.kafka.clients.admin.NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(PARTITIONS).replicas(REPLICAS).build();
    }

    private static String rootMessage(Throwable exception) {
        Throwable root = exception;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
