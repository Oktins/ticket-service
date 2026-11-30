package by.ticketflow.ticket.notification.application;

import by.ticketflow.contracts.SlaBreached;
import by.ticketflow.contracts.TicketAssigned;
import by.ticketflow.contracts.TicketEvent;
import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.notification.infrastructure.TelegramProperties;
import by.ticketflow.ticket.ticket.application.TicketUsageQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class TelegramNotifications {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
            .withZone(ZoneId.of("Europe/Minsk"));
    private static final Map<String, String> PRIORITIES = Map.of("LOW", "Низкий", "MEDIUM", "Средний",
            "HIGH", "Высокий", "CRITICAL", "Критический");
    private static final Map<String, String> STATUSES = Map.of("NEW", "Новое", "ASSIGNED", "Назначено",
            "IN_PROGRESS", "В работе", "WAITING_CUSTOMER", "Ожидает клиента", "RESOLVED", "Решено",
            "CLOSED", "Закрыто", "CANCELLED", "Отменено");

    private final SettingsService settings;
    private final TicketUsageQueryService tickets;
    private final TelegramNotifier notifier;
    private final TelegramProperties properties;

    public void handle(TicketEvent event) {
        boolean breach = event instanceof SlaBreached overdue && "RESOLUTION".equals(overdue.kind());
        boolean critical = event instanceof TicketAssigned assigned && "CRITICAL".equals(event.priority())
                && ("AI".equals(assigned.routingMethod()) || "RULES".equals(assigned.routingMethod()));
        if (!breach && !critical) {
            return;
        }
        try {
            if (!notifier.configured() || !settings.getBoolean("telegram.enabled") || event.groupId() == null) {
                log.debug("Telegram skipped for ticket {}", event.ticketId());
                return;
            }
            var context = tickets.telegramContext(event.ticketId(), event.groupId()).orElse(null);
            if (context == null || context.chatId() == null || context.chatId().isBlank()) {
                log.debug("Telegram chat not configured for ticket {}", event.ticketId());
                return;
            }
            var due = event instanceof SlaBreached overdue ? overdue.dueAt() : context.dueAt();
            String message = "🔴 " + event.number() + " · " + PRIORITIES.getOrDefault(event.priority(), event.priority())
                    + " · " + context.group() + "\n"
                    + (breach ? "Нарушен срок решения" : "Назначено критическое обращение")
                    + " · " + STATUSES.getOrDefault(context.status(), context.status())
                    + (due == null ? "" : " (срок " + DATE.format(due) + ")") + "\n"
                    + properties.appPublicUrl().replaceAll("/+$", "") + "/tickets/" + event.ticketId();
            notifier.send(context.chatId(), message);
        } catch (RuntimeException exception) {
            log.warn("Telegram notification for ticket {} failed: {}", event.ticketId(),
                    exception.getClass().getSimpleName());
        }
    }
}
