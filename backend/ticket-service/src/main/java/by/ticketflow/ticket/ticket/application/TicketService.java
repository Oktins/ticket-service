package by.ticketflow.ticket.ticket.application;

import by.ticketflow.ticket.calendar.application.BusinessCalendarService;

import by.ticketflow.contracts.AiAnalysisRequested;
import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.assistant.application.AiSuggestionService;
import by.ticketflow.ticket.assistant.application.AssistantService;
import by.ticketflow.ticket.admin.domain.Category;
import by.ticketflow.ticket.admin.domain.SupportGroup;
import by.ticketflow.ticket.common.api.PageRequests;
import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.common.domain.CommentSource;
import by.ticketflow.ticket.common.domain.CommentVisibility;
import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.SlaStatus;
import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.TicketChannel;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.common.exception.AccessDeniedBusinessException;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.exception.ConflictException;
import by.ticketflow.ticket.common.security.CurrentUser;
import by.ticketflow.ticket.common.security.SecurityUtils;
import by.ticketflow.ticket.routing.application.RoutingMethod;
import by.ticketflow.ticket.routing.application.RoutingService;
import by.ticketflow.ticket.routing.application.TicketRoutingRequested;
import by.ticketflow.ticket.sla.application.SlaService;
import by.ticketflow.ticket.ticket.api.TicketDtos.AssignRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.ClassificationRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.CommentRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.CommentResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.CreateTicketRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.EscalateRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.FeedbackRequest;
import by.ticketflow.ticket.ticket.api.TicketDtos.FeedbackResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.HistoryResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.TicketDetailsResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.TicketSummaryResponse;
import by.ticketflow.ticket.ticket.api.TicketDtos.TransitionRequest;
import by.ticketflow.ticket.ticket.application.TicketSpecifications.Search;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.domain.TicketComment;
import by.ticketflow.ticket.ticket.domain.TicketFeedback;
import by.ticketflow.ticket.ticket.domain.TicketHistory;
import by.ticketflow.ticket.ticket.domain.TicketStateMachine;
import by.ticketflow.ticket.ticket.domain.TransitionCommand;
import by.ticketflow.ticket.ticket.infrastructure.TicketCommentRepository;
import by.ticketflow.ticket.ticket.infrastructure.TicketFeedbackRepository;
import by.ticketflow.ticket.ticket.infrastructure.TicketHistoryRepository;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import by.ticketflow.ticket.user.application.UserAccountService;
import by.ticketflow.ticket.user.domain.UserAccount;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class TicketService {

    private static final Set<HistoryEventType> CLIENT_HISTORY = EnumSet.of(
            HistoryEventType.CREATED, HistoryEventType.STATUS_CHANGED, HistoryEventType.REOPENED);

    private final TicketRepository ticketRepository;
    private final BusinessCalendarService calendar;
    private final TicketCommentRepository commentRepository;
    private final TicketHistoryRepository historyRepository;
    private final TicketFeedbackRepository feedbackRepository;
    private final TicketAccessService access;
    private final TicketStateMachine stateMachine;
    private final TicketSupport support;
    private final CatalogAdminService catalog;
    private final UserAccountService users;
    private final SlaService slaService;
    private final SettingsService settings;
    private final TicketEventPublisher events;
    private final RoutingService routing;
    private final AssistantService assistant;
    private final AiSuggestionService aiSuggestions;
    private final ApplicationEventPublisher applicationEvents;
    private final Clock clock;

    @Transactional
    public TicketDetailsResponse create(CreateTicketRequest request) {
        CurrentUser actor = SecurityUtils.current();
        if (actor.role() != UserRole.CLIENT) {
            throw new AccessDeniedBusinessException("Создавать обращения может только клиент");
        }
        UserAccount client = users.require(actor.id());
        Instant now = clock.instant();
        Ticket ticket = new Ticket();
        ticket.setNumber(support.nextNumber());
        ticket.setSubject(request.subject().trim());
        ticket.setDescription(request.description().trim());
        ticket.setStatus(TicketStatus.NEW);
        ticket.setPriority(Priority.MEDIUM);
        if (request.assistantSuggestionId() != null) {
            // Обращение создано после ответа ассистента: ответ должен принадлежать этому клиенту.
            assistant.requireOwnAnswer(request.assistantSuggestionId(), actor.id());
            ticket.setChannel(TicketChannel.AI_ASSISTANT);
        } else {
            ticket.setChannel(TicketChannel.PORTAL);
        }
        ticket.setClient(client);
        ticket.setSlaStatus(SlaStatus.ON_TRACK);
        ticket.setCreatedAt(now);
        ticket.setUpdatedAt(now);
        if (request.categoryId() != null) {
            Category category = catalog.requireActiveCategory(request.categoryId());
            ticket.setCategory(category);
            ticket.setSupportGroup(category.getDefaultGroup());
        }
        slaService.applyInitial(ticket, now);
        Ticket saved = ticketRepository.save(ticket);
        history(saved, HistoryEventType.CREATED, null, TicketStatus.NEW.name(), actor.id(), null);
        events.created(saved, actor.id());
        if (settings.getBoolean("ai.enabled")) {
            events.aiAnalysisRequested(saved, catalog.listActiveCategories().stream()
                    .map(category -> new AiAnalysisRequested.CategoryRef(
                            category.id(), category.code(), category.name(), category.description()))
                    .toList());
        } else {
            // ИИ выключен: маршрутизация по правилам сразу после коммита.
            applicationEvents.publishEvent(new TicketRoutingRequested(saved.getId()));
        }
        withNumber(saved, () -> log.info("Ticket {} created by user {}", saved.getNumber(), actor.id()));
        return details(saved, actor);
    }

    @Transactional(readOnly = true)
    public PageResponse<TicketSummaryResponse> list(Search search, int page, int size, String sort) {
        CurrentUser actor = SecurityUtils.current();
        List<Long> groups = catalog.groupIdsOf(actor.id());
        Page<Ticket> result = ticketRepository.findAll(
                TicketSpecifications.of(search, actor, groups),
                PageRequests.of(page, size, sort, PageRequests.TICKET_SORT, "createdAt"));
        return PageResponse.of(result.map(TicketService::summary));
    }

    @Transactional(readOnly = true)
    public TicketDetailsResponse get(Long id) {
        CurrentUser actor = SecurityUtils.current();
        return details(access.require(id, actor), actor);
    }

    @Transactional
    public TicketDetailsResponse transition(Long id, TransitionRequest request) {
        if (request.action() == TicketAction.ASSIGN) {
            throw new BusinessRuleViolationException("Назначение выполняется запросом POST /tickets/{id}/assign");
        }
        if (request.action() == TicketAction.ESCALATE) {
            throw new BusinessRuleViolationException("Эскалация выполняется запросом POST /tickets/{id}/escalate");
        }
        if (request.action() == TicketAction.TAKE) {
            return take(id, request.version());
        }
        CurrentUser actor = SecurityUtils.current();
        Ticket ticket = access.require(id, actor);
        TicketSupport.checkVersion(ticket, request.version());
        String comment = TicketSupport.clip(request.comment(), 10000);
        String reason = TicketSupport.clip(request.reason(), 1000);
        TicketStatus previous = ticket.getStatus();
        command(ticket, actor, request.action(), TicketSupport.hasText(comment), TicketSupport.hasText(reason), null, false, false, false)
                .transit(stateMachine);
        if (request.action() == TicketAction.WAIT_CUSTOMER || request.action() == TicketAction.RESOLVE) {
            addPublicStaffComment(ticket, actor, comment);
        }
        applyTransition(ticket, actor, request.action(), previous, reason);
        return details(ticket, actor);
    }

    /** Закрывает решённое обращение по истечении срока подтверждения клиентом. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public boolean closeAutomatically(Long id, Instant now, int businessDays) {
        Ticket ticket = ticketRepository.findById(id).orElse(null);
        if (ticket == null || ticket.getStatus() != TicketStatus.RESOLVED || ticket.getResolvedAt() == null
                || now.isBefore(calendar.addBusinessDays(ticket.getResolvedAt(), businessDays))) {
            return false;
        }
        TicketStatus next = stateMachine.transit(new TransitionCommand(TicketAction.CLOSE, ticket.getStatus(),
                ticket.getClient().getId(), null, null, null, null,
                false, false, false, false, null, false, false, true));
        ticket.setStatus(next);
        ticket.setClosedAt(now);
        String text = "Обращение закрыто автоматически: решение не оспорено в течение "
                + businessDays + " рабочих дней";
        saveComment(ticket, null, text, CommentVisibility.PUBLIC, CommentSource.SYSTEM);
        history(ticket, HistoryEventType.STATUS_CHANGED, TicketStatus.RESOLVED.name(), next.name(), null, text);
        events.statusChanged(ticket, TicketStatus.RESOLVED, TicketAction.CLOSE, null);
        log.info("Ticket {} closed automatically", ticket.getNumber());
        return true;
    }

    @Transactional
    public TicketDetailsResponse take(Long id, Long version) {
        CurrentUser actor = SecurityUtils.current();
        Ticket ticket = access.require(id, actor);
        TicketSupport.checkVersion(ticket, version);
        boolean inGroup = ticket.getSupportGroup() != null
                && catalog.isMember(actor.id(), ticket.getSupportGroup().getId());
        TicketStatus next = command(ticket, actor, TicketAction.TAKE, false, false, null, inGroup, support.withinLoad(actor.id()), false)
                .transit(stateMachine);
        assign(ticket, users.require(actor.id()), actor, TicketAction.TAKE, next);
        return details(ticket, actor);
    }

    @Transactional
    public TicketDetailsResponse assign(Long id, AssignRequest request) {
        CurrentUser actor = SecurityUtils.current();
        if (actor.role() != UserRole.SUPERVISOR) {
            throw new AccessDeniedBusinessException("Назначать исполнителя может руководитель");
        }
        Ticket ticket = access.require(id, actor);
        TicketSupport.checkVersion(ticket, request.version());
        if (ticket.getSupportGroup() == null) {
            throw new BusinessRuleViolationException("У обращения нет группы, назначить исполнителя нельзя");
        }
        UserAccount assignee = users.require(request.assigneeId());
        boolean inGroup = catalog.isMember(assignee.getId(), ticket.getSupportGroup().getId());
        boolean agent = assignee.getRole().getCode() == UserRole.AGENT && assignee.getStatus() == UserStatus.ACTIVE;
        TicketStatus next = command(ticket, actor, TicketAction.ASSIGN, false, false, null, false, false, false)
                .withTarget(inGroup, agent)
                .transit(stateMachine);
        assign(ticket, assignee, actor, TicketAction.ASSIGN, next);
        return details(ticket, actor);
    }

    @Transactional
    public TicketDetailsResponse escalate(Long id, EscalateRequest request) {
        CurrentUser actor = SecurityUtils.current();
        Ticket ticket = access.require(id, actor);
        TicketSupport.checkVersion(ticket, request.version());
        SupportGroup target = catalog.requireActiveGroup(request.groupId());
        String reason = TicketSupport.clip(request.reason(), 1000);
        command(ticket, actor, TicketAction.ESCALATE, false, TicketSupport.hasText(reason), target.getId(), false, false, false)
                .transit(stateMachine);
        String oldGroup = ticket.getSupportGroup() == null ? null : ticket.getSupportGroup().getName();
        Long oldGroupId = ticket.getSupportGroup() == null ? null : ticket.getSupportGroup().getId();
        Long previousAssignee = ticket.getAssignee() == null ? null : ticket.getAssignee().getId();
        TicketStatus previous = ticket.getStatus();
        ticket.setSupportGroup(target);
        ticket.setAssignee(null);
        ticket.setAssignedAt(null);
        ticket.setStatus(TicketStatus.NEW);
        ticket.setEscalationLevel((short) (ticket.getEscalationLevel() + 1));
        history(ticket, HistoryEventType.ESCALATED, oldGroup, target.getName(), actor.id(), reason);
        if (previous != TicketStatus.NEW) {
            history(ticket, HistoryEventType.STATUS_CHANGED, previous.name(), TicketStatus.NEW.name(), actor.id(), reason);
            events.statusChanged(ticket, previous, TicketAction.ESCALATE, actor.id());
        }
        events.escalated(ticket, oldGroupId, target.getId(), actor.id());
        // FR-20: повторная маршрутизация внутри новой группы; категория не меняется.
        routing.assignWithinGroup(ticket, RoutingMethod.RULES, previousAssignee);
        withNumber(ticket, () -> log.info("Ticket {} escalated to group {} by {}", ticket.getNumber(), target.getId(), actor.id()));
        return details(ticket, actor);
    }

    @Transactional
    public TicketDetailsResponse classify(Long id, ClassificationRequest request) {
        CurrentUser actor = SecurityUtils.current();
        if (actor.role() != UserRole.AGENT && actor.role() != UserRole.SUPERVISOR) {
            throw new AccessDeniedBusinessException("Классификацию меняют агент и руководитель");
        }
        Ticket ticket = access.require(id, actor);
        TicketSupport.checkVersion(ticket, request.version());
        if (request.categoryId() == null && request.priority() == null) {
            throw new BusinessRuleViolationException("Укажите категорию или приоритет");
        }
        String reason = TicketSupport.clip(request.reason(), 1000);
        Category category = request.categoryId() == null ? null : catalog.requireActiveCategory(request.categoryId());
        boolean changed = routing.reclassify(ticket, category, request.priority(), actor.id(), reason);
        if (!changed) {
            throw new BusinessRuleViolationException("Классификация не изменилась");
        }
        return details(ticket, actor);
    }

    @Transactional(readOnly = true)
    public List<CommentResponse> comments(Long id) {
        CurrentUser actor = SecurityUtils.current();
        Ticket ticket = access.require(id, actor);
        return commentRepository.findByTicketIdOrderByCreatedAtAsc(ticket.getId()).stream()
                .filter(comment -> visible(comment, actor))
                .map(TicketService::comment)
                .toList();
    }

    @Transactional
    public CommentResponse addComment(Long id, CommentRequest request) {
        CurrentUser actor = SecurityUtils.current();
        if (actor.role() == UserRole.ADMIN) {
            throw new AccessDeniedBusinessException("Администратор не ведёт переписку по обращениям");
        }
        if (actor.role() == UserRole.CLIENT && request.visibility() == CommentVisibility.INTERNAL) {
            throw new BusinessRuleViolationException("Клиент не может оставлять внутренние комментарии");
        }
        boolean fromDraft = request.aiSuggestionId() != null;
        if (fromDraft && !actor.isStaff()) {
            throw new AccessDeniedBusinessException("Черновик ИИ отправляет сотрудник");
        }
        Ticket ticket = access.require(id, actor);
        UserAccount author = users.require(actor.id());
        TicketComment comment = saveComment(ticket, author, request.body().trim(), request.visibility(),
                fromDraft ? CommentSource.AI_DRAFT : CommentSource.MANUAL);
        if (fromDraft) {
            comment.setAiSuggestionId(request.aiSuggestionId());
            aiSuggestions.useDraft(request.aiSuggestionId(), ticket, comment, actor.id());
        }
        events.commentAdded(ticket, comment, actor.role(), actor.id());
        if (request.visibility() == CommentVisibility.PUBLIC && actor.isStaff() && ticket.getFirstRespondedAt() == null) {
            ticket.setFirstRespondedAt(clock.instant());
        }
        if (actor.role() == UserRole.CLIENT
                && request.visibility() == CommentVisibility.PUBLIC
                && ticket.getStatus() == TicketStatus.WAITING_CUSTOMER) {
            resumeAutomatically(ticket, actor);
        }
        return comment(comment);
    }

    @Transactional(readOnly = true)
    public List<HistoryResponse> history(Long id) {
        CurrentUser actor = SecurityUtils.current();
        Ticket ticket = access.require(id, actor);
        List<TicketHistory> events = actor.role() == UserRole.CLIENT
                ? historyRepository.findByTicketIdAndEventTypeInOrderByCreatedAtAsc(ticket.getId(), CLIENT_HISTORY)
                : historyRepository.findByTicketIdOrderByCreatedAtAsc(ticket.getId());
        Map<Long, String> names = users.names(events.stream().map(TicketHistory::getActorId).filter(java.util.Objects::nonNull).toList());
        return events.stream().map(event -> historyResponse(event, names)).toList();
    }

    @Transactional
    public FeedbackResponse feedback(Long id, FeedbackRequest request) {
        CurrentUser actor = SecurityUtils.current();
        Ticket ticket = access.require(id, actor);
        if (actor.role() != UserRole.CLIENT || !ticket.getClient().getId().equals(actor.id())) {
            throw new AccessDeniedBusinessException("Оценку ставит клиент — автор обращения");
        }
        if (ticket.getStatus() != TicketStatus.RESOLVED && ticket.getStatus() != TicketStatus.CLOSED) {
            throw new BusinessRuleViolationException("Оценить можно только решённое или закрытое обращение");
        }
        if (feedbackRepository.existsByTicketId(ticket.getId())) {
            throw new ConflictException("Оценка по этому обращению уже сохранена");
        }
        TicketFeedback feedback = new TicketFeedback();
        feedback.setTicket(ticket);
        feedback.setRating(request.rating().shortValue());
        feedback.setComment(TicketSupport.clip(request.comment(), 1000));
        feedback.setCreatedAt(clock.instant());
        feedback = feedbackRepository.save(feedback);
        return new FeedbackResponse(feedback.getRating(), feedback.getComment(), feedback.getCreatedAt());
    }

    private void applyTransition(Ticket ticket, CurrentUser actor, TicketAction action, TicketStatus previous, String reason) {
        Instant now = clock.instant();
        switch (action) {
            case START -> ticket.setStatus(TicketStatus.IN_PROGRESS);
            case WAIT_CUSTOMER -> {
                ticket.setStatus(TicketStatus.WAITING_CUSTOMER);
                ticket.setSlaPausedAt(now);
            }
            case RESUME -> {
                slaService.applyPause(ticket, ticket.getSlaPausedAt(), now);
                ticket.setStatus(TicketStatus.IN_PROGRESS);
            }
            case RESOLVE -> {
                ticket.setStatus(TicketStatus.RESOLVED);
                ticket.setResolvedAt(now);
                if (ticket.getSlaStatus() != SlaStatus.BREACHED) {
                    ticket.setSlaStatus(SlaStatus.MET);
                }
            }
            case CLOSE -> {
                ticket.setStatus(TicketStatus.CLOSED);
                ticket.setClosedAt(now);
            }
            case REOPEN -> {
                ticket.setStatus(TicketStatus.IN_PROGRESS);
                ticket.setReopenCount((short) (ticket.getReopenCount() + 1));
                ticket.setResolvedAt(null);
                if (ticket.getSlaStatus() == SlaStatus.MET) {
                    ticket.setSlaStatus(SlaStatus.ON_TRACK);
                }
                history(ticket, HistoryEventType.REOPENED, previous.name(), TicketStatus.IN_PROGRESS.name(), actor.id(), reason);
            }
            case CANCEL -> ticket.setStatus(TicketStatus.CANCELLED);
            default -> throw new BusinessRuleViolationException("Действие не поддерживается этим запросом");
        }
        if (action != TicketAction.REOPEN) {
            history(ticket, HistoryEventType.STATUS_CHANGED, previous.name(), ticket.getStatus().name(), actor.id(), reason);
        }
        events.statusChanged(ticket, previous, action, actor.id());
        withNumber(ticket, () -> log.info(
                "Ticket {} status changed from {} to {} by {}",
                ticket.getNumber(), previous, ticket.getStatus(), actor.id()));
    }

    private void resumeAutomatically(Ticket ticket, CurrentUser actor) {
        TicketStatus previous = ticket.getStatus();
        command(ticket, actor, TicketAction.RESUME, false, false, null, false, false, true).transit(stateMachine);
        slaService.applyPause(ticket, ticket.getSlaPausedAt(), clock.instant());
        ticket.setStatus(TicketStatus.IN_PROGRESS);
        history(ticket, HistoryEventType.STATUS_CHANGED, previous.name(), TicketStatus.IN_PROGRESS.name(), actor.id(), null);
        events.statusChanged(ticket, previous, TicketAction.RESUME, actor.id());
        withNumber(ticket, () -> log.info(
                "Ticket {} status changed from {} to {} by {}",
                ticket.getNumber(), previous, ticket.getStatus(), actor.id()));
    }

    private void assign(Ticket ticket, UserAccount assignee, CurrentUser actor, TicketAction action, TicketStatus nextStatus) {
        TicketStatus previous = ticket.getStatus();
        Long previousAssignee = ticket.getAssignee() == null ? null : ticket.getAssignee().getId();
        ticket.setAssignee(assignee);
        ticket.setAssignedAt(clock.instant());
        ticket.setStatus(nextStatus);
        if (previous != nextStatus) {
            history(ticket, HistoryEventType.STATUS_CHANGED, previous.name(), nextStatus.name(), actor.id(), null);
            events.statusChanged(ticket, previous, action, actor.id());
        }
        events.assigned(ticket, previousAssignee, action == TicketAction.TAKE ? "TAKE" : "MANUAL", actor.id());
        history(ticket, HistoryEventType.ASSIGNED,
                previousAssignee == null ? null : Long.toString(previousAssignee),
                Long.toString(assignee.getId()),
                actor.id(),
                null);
        withNumber(ticket, () -> log.info(
                "Ticket {} assigned to user {} by {}", ticket.getNumber(), assignee.getId(), action));
    }

    private void addPublicStaffComment(Ticket ticket, CurrentUser actor, String body) {
        TicketComment comment = saveComment(ticket, users.require(actor.id()), body, CommentVisibility.PUBLIC, CommentSource.MANUAL);
        events.commentAdded(ticket, comment, actor.role(), actor.id());
        if (ticket.getFirstRespondedAt() == null) {
            ticket.setFirstRespondedAt(clock.instant());
        }
    }

    private TicketComment saveComment(
            Ticket ticket,
            UserAccount author,
            String body,
            CommentVisibility visibility,
            CommentSource source) {
        TicketComment comment = new TicketComment();
        comment.setTicket(ticket);
        comment.setAuthor(author);
        comment.setBody(body);
        comment.setVisibility(visibility);
        comment.setSource(source);
        comment.setCreatedAt(clock.instant());
        return commentRepository.save(comment);
    }

    private void history(Ticket ticket, HistoryEventType type, String oldValue, String newValue, Long actorId, String comment) {
        support.history(ticket, type, oldValue, newValue, actorId, comment);
    }

    private TicketDetailsResponse details(Ticket ticket, CurrentUser actor) {
        List<CommentResponse> comments = commentRepository.findByTicketIdOrderByCreatedAtAsc(ticket.getId()).stream()
                .filter(comment -> visible(comment, actor))
                .map(TicketService::comment)
                .toList();
        List<TicketHistory> events = actor.role() == UserRole.CLIENT
                ? historyRepository.findByTicketIdAndEventTypeInOrderByCreatedAtAsc(ticket.getId(), CLIENT_HISTORY)
                : historyRepository.findByTicketIdOrderByCreatedAtAsc(ticket.getId());
        Map<Long, String> names = users.names(events.stream()
                .map(TicketHistory::getActorId)
                .filter(java.util.Objects::nonNull)
                .toList());
        List<HistoryResponse> history = events.stream().map(event -> historyResponse(event, names)).toList();
        FeedbackResponse feedback = feedbackRepository.findByTicketId(ticket.getId())
                .map(item -> new FeedbackResponse(item.getRating(), item.getComment(), item.getCreatedAt()))
                .orElse(null);
        return new TicketDetailsResponse(summary(ticket), comments, history, feedback);
    }

    private static boolean visible(TicketComment comment, CurrentUser actor) {
        return actor.role() != UserRole.CLIENT || comment.getVisibility() == CommentVisibility.PUBLIC;
    }

    static TicketSummaryResponse summary(Ticket ticket) {
        return new TicketSummaryResponse(
                ticket.getId(),
                ticket.getNumber(),
                ticket.getSubject(),
                ticket.getDescription(),
                ticket.getStatus(),
                ticket.getPriority(),
                ticket.getChannel(),
                ticket.getClient().getId(),
                ticket.getClient().getFullName(),
                ticket.getCategory() == null ? null : ticket.getCategory().getId(),
                ticket.getCategory() == null ? null : ticket.getCategory().getName(),
                ticket.getSupportGroup() == null ? null : ticket.getSupportGroup().getId(),
                ticket.getSupportGroup() == null ? null : ticket.getSupportGroup().getName(),
                ticket.getAssignee() == null ? null : ticket.getAssignee().getId(),
                ticket.getAssignee() == null ? null : ticket.getAssignee().getFullName(),
                ticket.getSlaPolicy() == null ? null : ticket.getSlaPolicy().getId(),
                ticket.getFirstResponseDueAt(),
                ticket.getResolutionWarningAt(),
                ticket.getResolutionDueAt(),
                ticket.getFirstRespondedAt(),
                ticket.isFirstResponseBreached(),
                ticket.getSlaStatus(),
                ticket.getSlaPausedAt(),
                ticket.getSlaPausedMinutes(),
                ticket.getEscalationLevel(),
                ticket.getReopenCount(),
                ticket.getAssignedAt(),
                ticket.getResolvedAt(),
                ticket.getClosedAt(),
                ticket.getVersion(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt());
    }

    private static CommentResponse comment(TicketComment comment) {
        return new CommentResponse(
                comment.getId(),
                comment.getAuthor() == null ? null : comment.getAuthor().getId(),
                comment.getAuthor() == null ? null : comment.getAuthor().getFullName(),
                comment.getBody(),
                comment.getVisibility(),
                comment.getSource().name(),
                comment.getCreatedAt());
    }

    private static HistoryResponse historyResponse(TicketHistory event, Map<Long, String> names) {
        return new HistoryResponse(
                event.getId(),
                event.getEventType(),
                event.getOldValue(),
                event.getNewValue(),
                event.getActorId(),
                event.getActorId() == null ? null : names.get(event.getActorId()),
                event.getComment(),
                event.getCreatedAt());
    }

    private TransitionDraft command(
            Ticket ticket,
            CurrentUser actor,
            TicketAction action,
            boolean hasComment,
            boolean hasReason,
            Long targetGroupId,
            boolean inGroup,
            boolean withinLoad,
            boolean automatic) {
        return new TransitionDraft(ticket, actor, action, hasComment, hasReason, targetGroupId, inGroup, withinLoad, automatic, false, false);
    }

    private void withNumber(Ticket ticket, Runnable action) {
        MDC.put("ticketNumber", ticket.getNumber());
        try {
            action.run();
        } finally {
            MDC.remove("ticketNumber");
        }
    }

    private record TransitionDraft(
            Ticket ticket,
            CurrentUser actor,
            TicketAction action,
            boolean hasComment,
            boolean hasReason,
            Long targetGroupId,
            boolean inGroup,
            boolean withinLoad,
            boolean automatic,
            boolean targetInGroup,
            boolean targetIsAgent
    ) {
        private TransitionDraft withTarget(boolean inGroup, boolean isAgent) {
            return new TransitionDraft(ticket, actor, action, hasComment, hasReason, targetGroupId, this.inGroup, withinLoad, automatic, inGroup, isAgent);
        }

        private TicketStatus transit(TicketStateMachine machine) {
            return machine.transit(new TransitionCommand(
                    action,
                    ticket.getStatus(),
                    ticket.getClient().getId(),
                    ticket.getAssignee() == null ? null : ticket.getAssignee().getId(),
                    ticket.getSupportGroup() == null ? null : ticket.getSupportGroup().getId(),
                    actor.role(),
                    actor.id(),
                    inGroup,
                    withinLoad,
                    hasComment,
                    hasReason,
                    targetGroupId,
                    targetInGroup,
                    targetIsAgent,
                    automatic));
        }
    }
}
