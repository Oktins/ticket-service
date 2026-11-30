package by.ticketflow.ticket.ticket.infrastructure;

import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.ticket.application.TicketService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Component
@ConditionalOnProperty(name = "ticketflow.tickets.auto-close.enabled", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class AutoCloseJob {

    private final TicketRepository tickets;
    private final TicketService service;
    private final SettingsService settings;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${ticketflow.tickets.auto-close.interval:1h}",
            initialDelayString = "${ticketflow.tickets.auto-close.interval:1h}")
    public void run() {
        int days = settings.getInt("tickets.auto_close_business_days");
        Instant now = clock.instant();
        Instant latestResolvedAt = now.minus(days, ChronoUnit.DAYS);
        long after = 0;
        List<Long> ids;
        while (!(ids = tickets.findAutoCloseCandidates(after, latestResolvedAt)).isEmpty()) {
            for (Long id : ids) {
                try {
                    service.closeAutomatically(id, now, days);
                } catch (OptimisticLockingFailureException ignored) {
                    log.debug("Auto-close deferred for ticket {}", id);
                } catch (RuntimeException exception) {
                    log.error("Auto-close failed for ticket {}: {}", id, exception.getClass().getSimpleName());
                }
            }
            after = ids.getLast();
        }
    }
}
