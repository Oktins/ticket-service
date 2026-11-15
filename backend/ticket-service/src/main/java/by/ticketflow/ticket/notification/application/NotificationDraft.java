package by.ticketflow.ticket.notification.application;

import by.ticketflow.ticket.notification.domain.NotificationType;

/**
 * Уведомление, которое нужно создать для получателя.
 */
public record NotificationDraft(Long recipientId, NotificationType type, String title, String message) {
}
