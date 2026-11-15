package by.ticketflow.ticket.routing.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Ветка «ИИ выключен»: маршрутизация по правилам сразу после коммита создания обращения.
 * Ошибка маршрутизации не влияет на уже созданное обращение — его подберёт резервная джоба.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RoutingAfterCommitListener {

    private final RoutingService routingService;
    private final RoutingProperties properties;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTicketCreated(TicketRoutingRequested event) {
        if (!properties.afterCommitEnabled()) {
            return;
        }
        try {
            routingService.routeUnassigned(event.ticketId());
        } catch (RuntimeException exception) {
            log.error("Routing of ticket id {} after commit failed: {}", event.ticketId(), exception.toString());
        }
    }
}
