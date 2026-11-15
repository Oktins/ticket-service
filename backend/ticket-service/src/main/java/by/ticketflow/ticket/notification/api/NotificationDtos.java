package by.ticketflow.ticket.notification.api;

import by.ticketflow.ticket.notification.domain.NotificationType;

import java.time.Instant;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationResponse(
            Long id,
            Long ticketId,
            NotificationType type,
            String title,
            String message,
            boolean read,
            Instant createdAt,
            Instant readAt) {
    }

    public record UnreadCountResponse(long count) {
    }

    public record ReadAllResponse(int updated) {
    }
}
