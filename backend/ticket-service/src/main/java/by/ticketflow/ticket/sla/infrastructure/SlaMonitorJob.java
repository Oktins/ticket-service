package by.ticketflow.ticket.sla.infrastructure;

import by.ticketflow.ticket.sla.application.SlaMonitorService;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Алгоритм 3. Выбирает активные обращения с наступившим сроком пачками по ID.
 * Для каждого обращения отдельно проверяет первый ответ, срок решения и отметку 80 %.
 * История и события записываются вместе с обращением, а конфликт переносится на следующий проход.
 */
@Component
@ConditionalOnProperty(name = "ticketflow.sla.monitor.enabled", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class SlaMonitorJob {

    private final TicketRepository tickets;
    private final SlaMonitorService monitor;
    private final MeterRegistry metrics;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${ticketflow.sla.monitor.interval:60s}",
            initialDelayString = "${ticketflow.sla.monitor.interval:60s}")
    public void run() {
        Instant now = clock.instant();
        long after = 0;
        List<Long> ids;
        while (!(ids = tickets.findSlaCandidates(after, now)).isEmpty()) {
            for (Long id : ids) {
                try {
                    for (String kind : monitor.check(id, now)) {
                        metrics.counter("sla.breaches", "kind", kind).increment();
                    }
                } catch (OptimisticLockingFailureException ignored) {
                    log.debug("SLA check deferred for ticket {}", id);
                } catch (RuntimeException exception) {
                    log.error("SLA check failed for ticket {}: {}", id, exception.getClass().getSimpleName());
                }
            }
            after = ids.getLast();
        }
    }
}
