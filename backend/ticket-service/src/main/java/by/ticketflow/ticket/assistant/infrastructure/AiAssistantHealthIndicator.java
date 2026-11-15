package by.ticketflow.ticket.assistant.infrastructure;

import by.ticketflow.ticket.assistant.application.AssistantClient;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.health.autoconfigure.contributor.ConditionalOnEnabledHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Доступность ai-assistant-service. Входит в общий {@code /actuator/health}, но не в группу
 * readiness: без ИИ обращения создаются и маршрутизируются по правилам (NFR-04).
 */
@Component("aiAssistantHealthIndicator")
@ConditionalOnEnabledHealthIndicator("aiAssistant")
@RequiredArgsConstructor
public class AiAssistantHealthIndicator implements HealthIndicator {

    private final AssistantClient client;

    @Override
    public Health health() {
        return client.available() ? Health.up().build() : Health.down().build();
    }
}
