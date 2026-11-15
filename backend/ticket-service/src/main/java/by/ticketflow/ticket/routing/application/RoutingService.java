package by.ticketflow.ticket.routing.application;

import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.admin.domain.Category;
import by.ticketflow.ticket.admin.domain.SupportGroup;
import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.assistant.infrastructure.AiSuggestionRepository;
import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketAction;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.support.OptimisticRetry;
import by.ticketflow.ticket.notification.application.NotificationWriter;
import by.ticketflow.ticket.notification.domain.NotificationType;
import by.ticketflow.ticket.routing.domain.AgentLoad;
import by.ticketflow.ticket.routing.domain.AgentSelector;
import by.ticketflow.ticket.routing.domain.RuleBasedClassifier;
import by.ticketflow.ticket.routing.infrastructure.AgentLoadRepository;
import by.ticketflow.ticket.sla.application.SlaService;
import by.ticketflow.ticket.ticket.application.TicketEventPublisher;
import by.ticketflow.ticket.ticket.application.TicketSupport;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.domain.TicketStateMachine;
import by.ticketflow.ticket.ticket.infrastructure.TicketHistoryRepository;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import by.ticketflow.ticket.user.application.UserAccountService;
import by.ticketflow.ticket.user.domain.UserAccount;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Алгоритм 1 — гибридная классификация и маршрутизация обращения (SPEC §8).
 *
 * <p>Вход: обращение, результат ИИ (может отсутствовать или иметь статус FAILED), настройки.</p>
 * <ol>
 *   <li>Если результат ИИ успешен, его уверенность не ниже {@code ai.auto_apply_threshold},
 *       а предложенная категория существует и активна — категория и приоритет берутся из ИИ,
 *       подсказка получает статус APPLIED, метод — «ИИ».</li>
 *   <li>Иначе категория и приоритет определяются по правилам ({@link RuleBasedClassifier}),
 *       метод — «правила». Подсказка ИИ ниже порога остаётся PENDING для решения агента.</li>
 *   <li>Если приоритет изменился, сроки SLA пересчитываются от момента создания
 *       с учётом накопленных пауз.</li>
 *   <li>Группа — группа по умолчанию выбранной категории. Обращение, эскалированное вручную,
 *       остаётся в своей группе.</li>
 *   <li>Кандидаты — активные пользователи с ролью AGENT из состава группы.</li>
 *   <li>Нагрузка кандидата — число его обращений в статусах ASSIGNED, IN_PROGRESS, WAITING_CUSTOMER.</li>
 *   <li>Кандидаты с нагрузкой не ниже {@code routing.max_active_tickets_per_agent} отбрасываются.
 *       Если не осталось никого, обращение остаётся NEW в очереди группы, а руководители группы
 *       один раз получают уведомление о перегрузке.</li>
 *   <li>Выбирается кандидат с наименьшей нагрузкой; при равенстве — тот, кто дольше не получал
 *       обращений; затем — с меньшим id.</li>
 *   <li>Назначение: статус ASSIGNED, {@code assigned_at = now}, записи истории
 *       (AI_APPLIED, CATEGORY_CHANGED, PRIORITY_CHANGED, ASSIGNED), событие {@code TicketAssigned}
 *       в outbox, метрика {@code tickets_routed_total{method}}.</li>
 * </ol>
 *
 * <p>Все изменения выполняются в одной транзакции. При конфликте оптимистической блокировки
 * (агент взял обращение одновременно с маршрутизацией) операция повторяется один раз.</p>
 */
@Slf4j
@Service
public class RoutingService {

    public static final String ROUTED_COUNTER = "tickets.routed";
    /** Значение {@code action} события смены статуса, вызванной сменой классификации. */
    public static final String RECLASSIFY_ACTION = "CLASSIFY";

    private static final Set<AiSuggestionStatus> DECIDED = EnumSet.of(
            AiSuggestionStatus.APPLIED, AiSuggestionStatus.ACCEPTED, AiSuggestionStatus.MODIFIED);
    private static final Set<TicketStatus> REROUTABLE = EnumSet.of(TicketStatus.NEW, TicketStatus.ASSIGNED);

    private final TicketRepository ticketRepository;
    private final TicketHistoryRepository historyRepository;
    private final AiSuggestionRepository suggestionRepository;
    private final AgentLoadRepository agentLoadRepository;
    private final CatalogAdminService catalog;
    private final SettingsService settings;
    private final SlaService slaService;
    private final UserAccountService users;
    private final TicketSupport support;
    private final TicketEventPublisher events;
    private final NotificationWriter notifications;
    private final TicketStateMachine stateMachine;
    private final RuleBasedClassifier classifier;
    private final MeterRegistry meters;
    private final Clock clock;
    private final TransactionTemplate newTransaction;

    public RoutingService(
            TicketRepository ticketRepository,
            TicketHistoryRepository historyRepository,
            AiSuggestionRepository suggestionRepository,
            AgentLoadRepository agentLoadRepository,
            CatalogAdminService catalog,
            SettingsService settings,
            SlaService slaService,
            UserAccountService users,
            TicketSupport support,
            TicketEventPublisher events,
            NotificationWriter notifications,
            TicketStateMachine stateMachine,
            RuleBasedClassifier classifier,
            MeterRegistry meters,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.ticketRepository = ticketRepository;
        this.historyRepository = historyRepository;
        this.suggestionRepository = suggestionRepository;
        this.agentLoadRepository = agentLoadRepository;
        this.catalog = catalog;
        this.settings = settings;
        this.slaService = slaService;
        this.users = users;
        this.support = support;
        this.events = events;
        this.notifications = notifications;
        this.stateMachine = stateMachine;
        this.classifier = classifier;
        this.meters = meters;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Маршрутизация без результата ИИ в отдельной транзакции: после создания при выключенном ИИ
     * и из резервной джобы. Обращение, которое уже назначено или не в статусе NEW, пропускается.
     */
    public void routeUnassigned(Long ticketId) {
        OptimisticRetry.once(() -> newTransaction.executeWithoutResult(status -> {
            Ticket ticket = ticketRepository.findDetailedById(ticketId).orElse(null);
            if (ticket == null || ticket.getStatus() != TicketStatus.NEW || ticket.getAssignee() != null) {
                return;
            }
            if (categoryDecided(ticket)) {
                // Категория уже определена (ИИ, агентом или эскалацией): остаются шаги 4–9.
                assignWithinGroup(ticket, RoutingMethod.RULES, null);
            } else {
                route(ticket, null);
            }
        }));
    }

    /**
     * Шаги 1–9 алгоритма для нового обращения без исполнителя.
     *
     * @param suggestion результат ИИ; {@code null}, если его нет
     * @return {@code true}, если исполнитель назначен
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean route(Ticket ticket, AiSuggestion suggestion) {
        Category category;
        Priority priority;
        RoutingMethod method;
        if (applicable(suggestion)) {
            // Шаг 1: уверенный результат ИИ.
            category = suggestion.getSuggestedCategory();
            priority = suggestion.getSuggestedPriority();
            method = RoutingMethod.AI;
            suggestion.setStatus(AiSuggestionStatus.APPLIED);
            suggestion.setDecidedAt(clock.instant());
        } else {
            // Шаг 2: классификация по правилам.
            RuleBasedClassifier.Result rules = classifier.classify(
                    ticket.getSubject(),
                    ticket.getDescription(),
                    catalog.categoryRules().stream()
                            .map(item -> new RuleBasedClassifier.CategoryRules(item.id(), item.code(), item.keywords()))
                            .toList(),
                    ticket.getCategory() == null ? null : ticket.getCategory().getId());
            category = catalog.findActiveCategory(rules.categoryId()).orElse(ticket.getCategory());
            priority = rules.priority();
            method = RoutingMethod.RULES;
        }
        if (category == null) {
            log.warn("Ticket {} has no category to route by", ticket.getNumber());
            return false;
        }

        String comment = "Метод: " + method.label();
        if (method == RoutingMethod.AI) {
            support.history(ticket, HistoryEventType.AI_APPLIED, null, category.getCode(), null,
                    "Уверенность " + suggestion.getConfidence() + ", приоритет " + priority);
        }
        applyCategory(ticket, category, null, comment);
        // Шаг 3: смена приоритета пересчитывает сроки SLA.
        applyPriority(ticket, priority, null, comment);
        // Шаг 4: группа по категории; эскалированное вручную обращение остаётся в своей группе.
        if (ticket.getEscalationLevel() == 0 || ticket.getSupportGroup() == null) {
            ticket.setSupportGroup(category.getDefaultGroup());
        }
        // Шаги 5–9.
        return assignWithinGroup(ticket, method, null);
    }

    /**
     * Шаги 5–9: выбор наименее загруженного агента группы и назначение.
     * Используется также после эскалации и после смены классификации.
     *
     * @param previousAssigneeId прежний исполнитель, если назначение повторное
     * @return {@code true}, если исполнитель назначен; {@code false} — в группе нет свободных агентов
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean assignWithinGroup(Ticket ticket, RoutingMethod method, Long previousAssigneeId) {
        SupportGroup group = ticket.getSupportGroup();
        if (group == null) {
            return false;
        }
        TicketStatus next = stateMachine.assignBySystem(ticket.getStatus());
        // Шаги 5–6: активные агенты группы и их нагрузка — одним запросом.
        List<AgentLoad> candidates = agentLoadRepository.findByGroup(group.getId());
        // Шаги 7–8.
        int limit = settings.getInt("routing.max_active_tickets_per_agent");
        Optional<AgentLoad> chosen = AgentSelector.select(candidates, limit);
        if (chosen.isEmpty()) {
            notifyOverload(ticket, group);
            return false;
        }
        // Шаг 9.
        UserAccount assignee = users.require(chosen.get().agentId());
        TicketStatus previous = ticket.getStatus();
        ticket.setAssignee(assignee);
        ticket.setAssignedAt(clock.instant());
        ticket.setStatus(next);
        support.history(ticket, HistoryEventType.STATUS_CHANGED, previous.name(), next.name(), null, null);
        support.history(ticket, HistoryEventType.ASSIGNED,
                previousAssigneeId == null ? null : Long.toString(previousAssigneeId),
                Long.toString(assignee.getId()), null, method.label());
        events.statusChanged(ticket, previous, TicketAction.ASSIGN.name(), null);
        events.assigned(ticket, previousAssigneeId, method.name(), null);
        Counter.builder(ROUTED_COUNTER)
                .description("Обращения, назначенные алгоритмом маршрутизации")
                .tag("method", method.name())
                .register(meters)
                .increment();
        withNumber(ticket, () -> log.info("Ticket {} assigned to user {} by {}",
                ticket.getNumber(), assignee.getId(), method));
        return true;
    }

    /**
     * Смена категории и приоритета агентом (FR-18). Общая точка для ручной смены классификации
     * и для решения по ИИ-подсказке.
     *
     * <p>Если новая категория ведёт в другую группу, а обращение ещё не в работе (NEW или ASSIGNED)
     * и не эскалировано вручную, оно переходит в новую группу: исполнитель сбрасывается и
     * назначается заново, счётчик эскалации не растёт. Обращение в работе группу не меняет:
     * перевести его в другую группу можно только эскалацией.</p>
     *
     * @param category новая категория или {@code null}, если она не меняется
     * @param priority новый приоритет или {@code null}, если он не меняется
     * @return {@code true}, если что-то изменилось
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean reclassify(Ticket ticket, Category category, Priority priority, Long actorId, String reason) {
        boolean categoryChanged = category != null && applyCategory(ticket, category, actorId, reason);
        boolean priorityChanged = priority != null && applyPriority(ticket, priority, actorId, reason);
        if (!categoryChanged) {
            return priorityChanged;
        }
        SupportGroup target = category.getDefaultGroup();
        SupportGroup current = ticket.getSupportGroup();
        if (current == null) {
            ticket.setSupportGroup(target);
            if (ticket.getStatus() == TicketStatus.NEW) {
                assignWithinGroup(ticket, RoutingMethod.RULES, null);
            }
            return true;
        }
        boolean otherGroup = !current.getId().equals(target.getId());
        if (otherGroup && REROUTABLE.contains(ticket.getStatus()) && ticket.getEscalationLevel() == 0) {
            Long previousAssigneeId = ticket.getAssignee() == null ? null : ticket.getAssignee().getId();
            TicketStatus previous = ticket.getStatus();
            ticket.setSupportGroup(target);
            ticket.setAssignee(null);
            ticket.setAssignedAt(null);
            if (previous != TicketStatus.NEW) {
                ticket.setStatus(TicketStatus.NEW);
                support.history(ticket, HistoryEventType.STATUS_CHANGED, previous.name(), TicketStatus.NEW.name(),
                        actorId, "Смена категории: обращение передано в группу «" + target.getName() + "»");
                events.statusChanged(ticket, previous, RECLASSIFY_ACTION, actorId);
            }
            assignWithinGroup(ticket, RoutingMethod.RULES, previousAssigneeId);
        }
        return true;
    }

    private boolean applicable(AiSuggestion suggestion) {
        if (suggestion == null
                || suggestion.getStatus() != AiSuggestionStatus.PENDING
                || suggestion.getConfidence() == null
                || suggestion.getSuggestedPriority() == null
                || suggestion.getSuggestedCategory() == null
                || !suggestion.getSuggestedCategory().isActive()) {
            return false;
        }
        return suggestion.getConfidence().doubleValue() >= settings.getDecimal("ai.auto_apply_threshold");
    }

    private boolean applyCategory(Ticket ticket, Category category, Long actorId, String comment) {
        Category old = ticket.getCategory();
        if (old != null && old.getId().equals(category.getId())) {
            return false;
        }
        ticket.setCategory(category);
        support.history(ticket, HistoryEventType.CATEGORY_CHANGED,
                old == null ? null : old.getCode(), category.getCode(), actorId, comment);
        return true;
    }

    private boolean applyPriority(Ticket ticket, Priority priority, Long actorId, String comment) {
        Priority old = ticket.getPriority();
        if (old == priority) {
            return false;
        }
        ticket.setPriority(priority);
        slaService.recalculate(ticket, ticket.getCreatedAt());
        support.history(ticket, HistoryEventType.PRIORITY_CHANGED, old.name(), priority.name(), actorId, comment);
        return true;
    }

    /** Категорию уже определял ИИ, агент или эскалация: правила её не пересматривают. */
    private boolean categoryDecided(Ticket ticket) {
        if (ticket.getCategory() == null) {
            return false;
        }
        return ticket.getEscalationLevel() > 0
                || historyRepository.existsByTicketIdAndEventType(ticket.getId(), HistoryEventType.CATEGORY_CHANGED)
                || suggestionRepository.existsByTicket_IdAndTypeAndStatusIn(
                        ticket.getId(), AiSuggestionType.CLASSIFICATION, DECIDED);
    }

    /** Уведомление о перегрузке: одно на пару (обращение, группа), сколько бы раз ни повторялась попытка. */
    private void notifyOverload(Ticket ticket, SupportGroup group) {
        UUID eventId = UUID.nameUUIDFromBytes(
                ("overload:" + ticket.getId() + ":" + group.getId()).getBytes(StandardCharsets.UTF_8));
        int created = notifications.notify(
                catalog.supervisorIdsOf(group.getId()),
                ticket.getId(),
                NotificationType.TICKET_ESCALATED,
                ticket.getNumber() + ": нет свободных агентов",
                "В группе «" + group.getName() + "» нет агентов с нагрузкой ниже лимита. "
                        + "Обращение ждёт в очереди группы.",
                eventId);
        if (created > 0) {
            withNumber(ticket, () -> log.warn("Ticket {} stays unassigned: group {} is overloaded",
                    ticket.getNumber(), group.getId()));
        }
    }

    private static void withNumber(Ticket ticket, Runnable action) {
        MDC.put("ticketNumber", ticket.getNumber());
        try {
            action.run();
        } finally {
            MDC.remove("ticketNumber");
        }
    }
}
