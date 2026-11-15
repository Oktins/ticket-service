package by.ticketflow.ticket.routing.infrastructure;

import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.routing.application.RoutingProperties;
import by.ticketflow.ticket.routing.application.RoutingService;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Резервная маршрутизация (SPEC §7.5): раз в 30 секунд подбирает новые обращения без исполнителя,
 * у которых истекло время ожидания результата ИИ ({@code ai.analysis_timeout_seconds}).
 * Так же подхватываются обращения, оставшиеся без исполнителя из-за перегрузки группы
 * или после эскалации.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RoutingFallbackJob {

    private final TicketRepository ticketRepository;
    private final RoutingService routingService;
    private final SettingsService settings;
    private final RoutingProperties properties;
    private final Clock clock;

    @Scheduled(
            fixedDelayString = "${ticketflow.routing.fallback.interval:30s}",
            initialDelayString = "${ticketflow.routing.fallback.interval:30s}")
    public void runOnSchedule() {
        if (properties.fallback().enabled()) {
            run();
        }
    }

    /**
     * @return сколько обращений было просмотрено
     */
    public int run() {
        Instant createdBefore = clock.instant().minusSeconds(settings.getInt("ai.analysis_timeout_seconds"));
        List<Long> ids = ticketRepository.findUnroutedIds(
                createdBefore, PageRequest.of(0, properties.fallback().batchSize()));
        for (Long id : ids) {
            try {
                routingService.routeUnassigned(id);
            } catch (RuntimeException exception) {
                log.error("Fallback routing of ticket id {} failed: {}", id, exception.toString());
            }
        }
        return ids.size();
    }
}
