package by.ticketflow.ticket.common.health;

import by.ticketflow.ticket.common.config.MessagingProperties;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Проверка доступности брокера Kafka через AdminClient с таймаутом (SPEC §13).
 */
@Component("kafkaHealthIndicator")
@RequiredArgsConstructor
public class KafkaHealthIndicator implements HealthIndicator {

    private final KafkaAdmin kafkaAdmin;
    private final MessagingProperties properties;

    @Override
    public Health health() {
        long timeout = properties.healthTimeout().toMillis();
        Map<String, Object> config = new HashMap<>(kafkaAdmin.getConfigurationProperties());
        config.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, (int) timeout);
        config.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, (int) timeout);
        AdminClient client = null;
        try {
            // Создание клиента тоже может упасть, например когда имя брокера не резолвится.
            client = AdminClient.create(config);
            int nodes = client.describeCluster().nodes().get(timeout, TimeUnit.MILLISECONDS).size();
            return Health.up().withDetail("nodes", nodes).build();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return Health.down().withDetail("error", "interrupted").build();
        } catch (Exception exception) {
            return Health.down().withDetail("error", exception.getClass().getSimpleName()).build();
        } finally {
            if (client != null) {
                client.close(Duration.ZERO);
            }
        }
    }
}
