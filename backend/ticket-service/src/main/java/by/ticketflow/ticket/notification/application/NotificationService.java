package by.ticketflow.ticket.notification.application;

import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.TicketEvent;
import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.common.exception.RequestValidationException;
import by.ticketflow.ticket.common.security.SecurityUtils;
import by.ticketflow.ticket.notification.api.NotificationDtos.NotificationResponse;
import by.ticketflow.ticket.notification.domain.Notification;
import by.ticketflow.ticket.notification.infrastructure.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/**
 * Уведомления в приложении: создание по событиям обращения и работа пользователя со своим списком.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository repository;
    private final NotificationRecipientResolver resolver;
    private final NotificationWriter writer;
    private final Clock clock;

    /**
     * Создаёт уведомления по событию. Идемпотентно: пара (событие, получатель) уникальна.
     *
     * @return сколько уведомлений создано
     */
    @Transactional
    public int handle(EventEnvelope<? extends TicketEvent> envelope) {
        TicketEvent event = envelope.payload();
        int created = 0;
        for (NotificationDraft draft : resolver.resolve(event)) {
            created += writer.notify(List.of(draft.recipientId()), event.ticketId(), draft.type(),
                    draft.title(), draft.message(), envelope.eventId());
        }
        return created;
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(int page, int size, boolean unreadOnly) {
        if (page < 0) {
            throw new RequestValidationException("Номер страницы не может быть отрицательным");
        }
        if (size < 1 || size > 100) {
            throw new RequestValidationException("Размер страницы должен быть от 1 до 100");
        }
        Long userId = SecurityUtils.current().id();
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<Notification> result = unreadOnly
                ? repository.findByRecipientIdAndReadFalse(userId, pageable)
                : repository.findByRecipientId(userId, pageable);
        return PageResponse.of(result.map(NotificationService::response));
    }

    @Transactional(readOnly = true)
    public long unreadCount() {
        return repository.countByRecipientIdAndReadFalse(SecurityUtils.current().id());
    }

    /** Чужое уведомление для пользователя не существует: ответ 404. */
    @Transactional
    public NotificationResponse markRead(Long id) {
        Notification notification = repository.findByIdAndRecipientId(id, SecurityUtils.current().id())
                .orElseThrow(() -> new NotFoundException("Уведомление не найдено"));
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(clock.instant());
        }
        return response(notification);
    }

    @Transactional
    public int markAllRead() {
        return repository.markAllRead(SecurityUtils.current().id(), clock.instant());
    }

    private static NotificationResponse response(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getTicketId(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt(),
                notification.getReadAt());
    }
}
