package by.ticketflow.ticket.notification.application;

import by.ticketflow.contracts.SlaBreached;
import by.ticketflow.contracts.SlaWarning;
import by.ticketflow.contracts.TicketAssigned;
import by.ticketflow.contracts.TicketCommentAdded;
import by.ticketflow.contracts.TicketCreated;
import by.ticketflow.contracts.TicketEscalated;
import by.ticketflow.contracts.TicketEvent;
import by.ticketflow.contracts.TicketStatusChanged;
import by.ticketflow.ticket.notification.domain.NotificationType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Определяет получателей и текст уведомлений по событию обращения.
 *
 * <p>Автор действия уведомление о своём действии не получает. Исключение — {@code TicketCreated}:
 * это подтверждение клиенту, что обращение зарегистрировано. Тексты содержат номер обращения
 * и не содержат персональных данных клиента.</p>
 */
public class NotificationRecipientResolver {

    private static final Map<String, String> STATUS_LABELS = Map.of(
            "NEW", "Новое",
            "ASSIGNED", "Назначено",
            "IN_PROGRESS", "В работе",
            "WAITING_CUSTOMER", "Ожидает клиента",
            "RESOLVED", "Решено",
            "CLOSED", "Закрыто",
            "CANCELLED", "Отменено");

    private final SupervisorDirectory supervisors;

    public NotificationRecipientResolver(SupervisorDirectory supervisors) {
        this.supervisors = supervisors;
    }

    public List<NotificationDraft> resolve(TicketEvent event) {
        return switch (event) {
            case TicketCreated created -> created(created);
            case TicketAssigned assigned -> assigned(assigned);
            case TicketStatusChanged changed -> statusChanged(changed);
            case TicketCommentAdded comment -> commentAdded(comment);
            case TicketEscalated escalated -> escalated(escalated);
            case SlaWarning warning -> slaWarning(warning);
            case SlaBreached breached -> slaBreached(breached);
            default -> List.of();
        };
    }

    private List<NotificationDraft> created(TicketCreated event) {
        return List.of(new NotificationDraft(
                event.clientId(), NotificationType.TICKET_CREATED,
                event.number() + ": обращение зарегистрировано",
                "Обращение " + event.number() + " принято. Мы сообщим, когда им займётся специалист."));
    }

    private List<NotificationDraft> assigned(TicketAssigned event) {
        List<NotificationDraft> result = new ArrayList<>();
        if (event.assigneeId() != null && !event.assigneeId().equals(event.actorId())) {
            result.add(new NotificationDraft(
                    event.assigneeId(), NotificationType.TICKET_ASSIGNED,
                    event.number() + ": назначено вам",
                    "Обращение " + event.number() + " назначено вам. Приоритет: " + event.priority() + "."));
        }
        if (event.previousAssigneeId() == null && !event.clientId().equals(event.actorId())) {
            result.add(new NotificationDraft(
                    event.clientId(), NotificationType.TICKET_ASSIGNED,
                    event.number() + ": назначен исполнитель",
                    "По обращению " + event.number() + " назначен специалист поддержки."));
        }
        return result;
    }

    private List<NotificationDraft> statusChanged(TicketStatusChanged event) {
        String title = event.number() + ": статус «" + label(event.newStatus()) + "»";
        String message = "Статус обращения " + event.number() + " изменён: «" + label(event.oldStatus())
                + "» → «" + label(event.newStatus()) + "».";
        boolean byClient = event.actorId() != null && event.actorId().equals(event.clientId());
        Long recipient = byClient ? event.assigneeId() : event.clientId();
        if (recipient == null || recipient.equals(event.actorId())) {
            return List.of();
        }
        return List.of(new NotificationDraft(recipient, NotificationType.STATUS_CHANGED, title, message));
    }

    private List<NotificationDraft> commentAdded(TicketCommentAdded event) {
        Long recipient;
        String message;
        if ("INTERNAL".equals(event.visibility())) {
            recipient = event.assigneeId();
            message = "В обращении " + event.number() + " появилась внутренняя заметка.";
        } else if (Objects.equals(event.actorId(), event.clientId())) {
            recipient = event.assigneeId();
            message = "Клиент ответил в обращении " + event.number() + ".";
        } else {
            recipient = event.clientId();
            message = "Специалист поддержки ответил в обращении " + event.number() + ".";
        }
        if (recipient == null || recipient.equals(event.actorId())) {
            return List.of();
        }
        return List.of(new NotificationDraft(
                recipient, NotificationType.NEW_COMMENT, event.number() + ": новый комментарий", message));
    }

    private List<NotificationDraft> escalated(TicketEscalated event) {
        return toAll(without(supervisors.supervisorsOf(event.toGroupId()), event.actorId()),
                NotificationType.TICKET_ESCALATED,
                event.number() + ": эскалация в вашу группу",
                "Обращение " + event.number() + " эскалировано в вашу группу.");
    }

    private List<NotificationDraft> slaWarning(SlaWarning event) {
        return toAll(assigneeOrSupervisors(event),
                NotificationType.SLA_WARNING,
                event.number() + ": срок под угрозой",
                "По обращению " + event.number() + " истекает " + kind(event.kind()) + ".");
    }

    private List<NotificationDraft> slaBreached(SlaBreached event) {
        Set<Long> recipients = new LinkedHashSet<>(assigneeOrSupervisors(event));
        if ("RESOLUTION".equals(event.kind())) {
            recipients.addAll(supervisors.supervisorsOf(event.groupId()));
        }
        return toAll(recipients,
                NotificationType.SLA_BREACHED,
                event.number() + ": срок нарушен",
                "По обращению " + event.number() + " нарушен " + kind(event.kind()) + ".");
    }

    private Set<Long> assigneeOrSupervisors(TicketEvent event) {
        if (event.assigneeId() != null) {
            return new LinkedHashSet<>(List.of(event.assigneeId()));
        }
        return new LinkedHashSet<>(supervisors.supervisorsOf(event.groupId()));
    }

    private static Set<Long> without(List<Long> ids, Long excluded) {
        Set<Long> result = new LinkedHashSet<>(ids);
        result.remove(excluded);
        return result;
    }

    private static List<NotificationDraft> toAll(Set<Long> recipients, NotificationType type, String title, String message) {
        return recipients.stream().map(id -> new NotificationDraft(id, type, title, message)).toList();
    }

    private static String label(String status) {
        return STATUS_LABELS.getOrDefault(status, status);
    }

    private static String kind(String kind) {
        return "FIRST_RESPONSE".equals(kind) ? "срок первого ответа" : "срок решения";
    }
}
