package by.ticketflow.ticket.ticket.domain;

import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.exception.IllegalTransitionException;

/**
 * Конечный автомат статусов обращения (раздел 5 спецификации).
 * <p>
 * Класс хранит таблицу разрешённых действий и проверяет роль и условия:
 * членство в группе, лимит нагрузки, обязательный комментарий или причину,
 * отличие новой группы при эскалации. Всё, чего нет в таблице, завершается
 * {@link IllegalTransitionException} (HTTP 409).
 * <p>
 * Побочные эффекты — запись истории, пауза SLA, сдвиг сроков, комментарий —
 * выполняет прикладной сервис после успешной проверки, в той же транзакции.
 * Автоматическое возобновление по комментарию клиента передаётся флагом
 * {@code automatic} и не требует, чтобы актёром был исполнитель.
 */
public final class TicketStateMachine {

    public TicketStatus transit(TransitionCommand command) {
        return switch (command.action()) {
            case ASSIGN -> assign(command);
            case TAKE -> take(command);
            case START -> start(command);
            case WAIT_CUSTOMER -> waitCustomer(command);
            case RESUME -> resume(command);
            case RESOLVE -> resolve(command);
            case CLOSE -> close(command);
            case REOPEN -> reopen(command);
            case CANCEL -> cancel(command);
            case ESCALATE -> escalate(command);
        };
    }

    /**
     * Назначение системой (алгоритм маршрутизации): допустимо только для нового обращения.
     * Проверку, что исполнитель — активный агент группы, выполняет сам алгоритм при отборе кандидатов.
     */
    public TicketStatus assignBySystem(TicketStatus status) {
        if (status != TicketStatus.NEW) {
            throw new IllegalTransitionException(
                    "Переход ASSIGN из статуса " + status + " запрещён для системы (ASSIGN)");
        }
        return TicketStatus.ASSIGNED;
    }

    private TicketStatus assign(TransitionCommand command) {
        requireStatus(command, TicketStatus.NEW, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_CUSTOMER);
        requireRole(command, UserRole.SUPERVISOR);
        if (!command.targetAssigneeInGroup() || !command.targetAssigneeIsAgent()) {
            throw denied(command, "Исполнитель должен быть активным агентом этой группы");
        }
        return command.status() == TicketStatus.NEW ? TicketStatus.ASSIGNED : command.status();
    }

    private TicketStatus take(TransitionCommand command) {
        requireStatus(command, TicketStatus.NEW);
        requireRole(command, UserRole.AGENT);
        if (command.groupId() == null || !command.actorInGroup()) {
            throw denied(command, "Агент не состоит в группе обращения");
        }
        if (!command.withinLoadLimit()) {
            throw denied(command, "Превышен лимит активных обращений агента");
        }
        return TicketStatus.ASSIGNED;
    }

    private TicketStatus start(TransitionCommand command) {
        requireStatus(command, TicketStatus.ASSIGNED);
        requireAssignee(command);
        return TicketStatus.IN_PROGRESS;
    }

    private TicketStatus waitCustomer(TransitionCommand command) {
        requireStatus(command, TicketStatus.IN_PROGRESS);
        requireAssignee(command);
        if (!command.hasComment()) {
            throw denied(command, "Нужен публичный комментарий с вопросом клиенту");
        }
        return TicketStatus.WAITING_CUSTOMER;
    }

    private TicketStatus resume(TransitionCommand command) {
        requireStatus(command, TicketStatus.WAITING_CUSTOMER);
        if (!command.automatic()) {
            requireAssignee(command);
        }
        return TicketStatus.IN_PROGRESS;
    }

    private TicketStatus resolve(TransitionCommand command) {
        requireStatus(command, TicketStatus.IN_PROGRESS);
        requireAssignee(command);
        if (!command.hasComment()) {
            throw denied(command, "Нужен публичный комментарий с решением");
        }
        return TicketStatus.RESOLVED;
    }

    private TicketStatus close(TransitionCommand command) {
        requireStatus(command, TicketStatus.RESOLVED);
        if (!command.automatic() || command.actorId() != null) {
            requireAuthor(command);
        }
        return TicketStatus.CLOSED;
    }

    private TicketStatus reopen(TransitionCommand command) {
        requireStatus(command, TicketStatus.RESOLVED);
        requireAuthor(command);
        if (!command.hasReason()) {
            throw denied(command, "Укажите причину переоткрытия");
        }
        return TicketStatus.IN_PROGRESS;
    }

    private TicketStatus cancel(TransitionCommand command) {
        requireStatus(command, TicketStatus.NEW, TicketStatus.ASSIGNED);
        requireAuthor(command);
        if (!command.hasReason()) {
            throw denied(command, "Укажите причину отмены");
        }
        return TicketStatus.CANCELLED;
    }

    private TicketStatus escalate(TransitionCommand command) {
        requireStatus(command, TicketStatus.NEW, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS);
        boolean supervisor = command.actorRole() == UserRole.SUPERVISOR;
        boolean assigneeAgent = command.actorRole() == UserRole.AGENT && isAssignee(command);
        if (!supervisor && !assigneeAgent) {
            throw denied(command, "Эскалировать может исполнитель или руководитель");
        }
        if (!command.hasReason()) {
            throw denied(command, "Укажите причину эскалации");
        }
        if (command.targetGroupId() == null || command.targetGroupId().equals(command.groupId())) {
            throw denied(command, "Новая группа должна отличаться от текущей");
        }
        return TicketStatus.NEW;
    }

    private void requireStatus(TransitionCommand command, TicketStatus... allowed) {
        for (TicketStatus status : allowed) {
            if (command.status() == status) {
                return;
            }
        }
        throw denied(command, "Переход " + command.action() + " из статуса " + command.status() + " запрещён");
    }

    private void requireRole(TransitionCommand command, UserRole role) {
        if (command.actorRole() != role) {
            throw denied(command, "Действие " + command.action() + " недоступно для роли " + command.actorRole());
        }
    }

    private void requireAssignee(TransitionCommand command) {
        if (!isAssignee(command)) {
            throw denied(command, "Действие доступно только исполнителю обращения");
        }
    }

    private void requireAuthor(TransitionCommand command) {
        if (command.actorRole() != UserRole.CLIENT || command.actorId() == null
                || !command.actorId().equals(command.clientId())) {
            throw denied(command, "Действие доступно только клиенту — автору обращения");
        }
    }

    private boolean isAssignee(TransitionCommand command) {
        return command.assigneeId() != null && command.assigneeId().equals(command.actorId());
    }

    private IllegalTransitionException denied(TransitionCommand command, String message) {
        return new IllegalTransitionException(message + " (" + command.action() + ")");
    }
}
