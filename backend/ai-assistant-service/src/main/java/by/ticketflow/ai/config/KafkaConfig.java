package by.ticketflow.ai.config;

import by.ticketflow.contracts.EventFormatException;
import by.ticketflow.contracts.Topics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.NewTopic;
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
 * Топики и обработка ошибок потребителя Kafka (SPEC §7.4).
 * Ошибка LLM сюда не попадает: она возвращается результатом со статусом FAILED.
 */
@Slf4j
@Configuration
public class KafkaConfig {

    public static final String DLT_COUNTER = "kafka.dlt.messages";

    @Bean
    public KafkaAdmin.NewTopics ticketflowTopics() {
        return new KafkaAdmin.NewTopics(
                topic(Topics.AI_ANALYSIS_REQUESTED),
                topic(Topics.AI_ANALYSIS_COMPLETED),
                topic(Topics.AI_ANALYSIS_REQUESTED_DLT));
    }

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
            log.error("Kafka message from {} partition {} offset {} moved to DLT",
                    record.topic(), record.partition(), record.offset());
            publisher.accept(record, exception);
        };
        ExponentialBackOff backOff = new ExponentialBackOff(
                properties.retryInitialInterval().toMillis(), properties.retryMultiplier());
        backOff.setMaxAttempts(properties.retryMaxAttempts());
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(EventFormatException.class, DeserializationException.class);
        return handler;
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(3).replicas(1).build();
    }
}
