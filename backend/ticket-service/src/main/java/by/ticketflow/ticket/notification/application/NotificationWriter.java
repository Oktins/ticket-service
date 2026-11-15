package by.ticketflow.ticket.notification.application;

import by.ticketflow.ticket.notification.domain.NotificationType;
import by.ticketflow.ticket.notification.infrastructure.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.UUID;

/**
 * Создаёт уведомления. Пара (событие, получатель) уникальна, поэтому повторная
 * обработка того же события новых уведомлений не добавляет.
 */
@Service
@RequiredArgsConstructor
public class NotificationWriter {

    private final NotificationRepository repository;
    private final Clock clock;

    /**
     * @return сколько уведомлений действительно создано
     */
    @Transactional
    public int notify(Collection<Long> recipientIds, Long ticketId, NotificationType type,
                      String title, String message, UUID sourceEventId) {
        int created = 0;
        for (Long recipientId : new LinkedHashSet<>(recipientIds)) {
            if (recipientId == null) {
                continue;
            }
            created += repository.insertIfAbsent(
                    recipientId, ticketId, type.name(), clip(title, 200), clip(message, 1000),
                    sourceEventId, clock.instant());
        }
        return created;
    }

    private static String clip(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
