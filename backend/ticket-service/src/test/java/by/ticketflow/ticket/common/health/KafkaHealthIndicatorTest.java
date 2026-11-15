package by.ticketflow.ticket.common.health;

import by.ticketflow.ticket.common.config.MessagingProperties;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.kafka.core.KafkaAdmin;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaHealthIndicatorTest {

    private static final MessagingProperties PROPERTIES = new MessagingProperties(
            Duration.ofSeconds(1), 2.0, 3, Duration.ofSeconds(5), Duration.ofMillis(500));

    @Test
    @DisplayName("Имя брокера не резолвится: DOWN, а не исключение")
    void health_unresolvableBroker_isDown() {
        Health health = indicator("kafka-host-that-does-not-exist.invalid:9092").health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsKey("error");
    }

    @Test
    @DisplayName("Брокер не отвечает: DOWN по таймауту")
    void health_unreachableBroker_isDown() {
        Health health = indicator("127.0.0.1:9").health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsKey("error");
    }

    private static KafkaHealthIndicator indicator(String bootstrapServers) {
        KafkaAdmin admin = new KafkaAdmin(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers));
        return new KafkaHealthIndicator(admin, PROPERTIES);
    }
}
