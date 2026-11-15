package by.ticketflow.ticket.routing;

import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.admin.application.CategoryRulesView;
import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.admin.domain.Category;
import by.ticketflow.ticket.admin.domain.SupportGroup;
import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.assistant.infrastructure.AiSuggestionRepository;
import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.notification.application.NotificationWriter;
import by.ticketflow.ticket.notification.domain.NotificationType;
import by.ticketflow.ticket.routing.application.RoutingMethod;
import by.ticketflow.ticket.routing.application.RoutingService;
import by.ticketflow.ticket.routing.domain.AgentLoad;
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
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RoutingServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-16T09:00:00Z");
    private static final long FIRST_LINE = 1;
    private static final long INFRA = 2;

    private final TicketRepository ticketRepository = mock(TicketRepository.class);
    private final TicketHistoryRepository historyRepository = mock(TicketHistoryRepository.class);
    private final AiSuggestionRepository suggestionRepository = mock(AiSuggestionRepository.class);
    private final AgentLoadRepository agentLoadRepository = mock(AgentLoadRepository.class);
    private final CatalogAdminService catalog = mock(CatalogAdminService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final SlaService slaService = mock(SlaService.class);
    private final UserAccountService users = mock(UserAccountService.class);
    private final TicketSupport support = mock(TicketSupport.class);
    private final TicketEventPublisher events = mock(TicketEventPublisher.class);
    private final NotificationWriter notifications = mock(NotificationWriter.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    private final SupportGroup firstLine = group(FIRST_LINE, "Первая линия");
    private final SupportGroup infra = group(INFRA, "Инфраструктура и сеть");
    private final Category access = category(1, "ACCESS", firstLine, true);
    private final Category network = category(2, "NETWORK", infra, true);
    private final Category general = category(8, "GENERAL", firstLine, true);

    private RoutingService service;

    @BeforeEach
    void setUp() {
        service = new RoutingService(
                ticketRepository, historyRepository, suggestionRepository, agentLoadRepository, catalog, settings,
                slaService, users, support, events, notifications, new TicketStateMachine(), new RuleBasedClassifier(),
                meters, Clock.fixed(NOW, ZoneOffset.UTC), mock(PlatformTransactionManager.class));
        when(settings.getDecimal("ai.auto_apply_threshold")).thenReturn(0.75);
        when(settings.getInt("routing.max_active_tickets_per_agent")).thenReturn(15);
        when(catalog.categoryRules()).thenReturn(List.of(
                new CategoryRulesView(1L, "ACCESS", Map.of("парол", 3, "вход", 1)),
                new CategoryRulesView(2L, "NETWORK", Map.of("vpn", 3, "сеть", 2)),
                new CategoryRulesView(8L, "GENERAL", Map.of("вопрос", 1))));
        when(catalog.findActiveCategory(1L)).thenReturn(Optional.of(access));
        when(catalog.findActiveCategory(2L)).thenReturn(Optional.of(network));
        when(catalog.findActiveCategory(8L)).thenReturn(Optional.of(general));
        when(catalog.supervisorIdsOf(anyLong())).thenReturn(List.of(900L));
        when(users.require(anyLong())).thenAnswer(call -> user(call.getArgument(0)));
        when(agentLoadRepository.findByGroup(FIRST_LINE)).thenReturn(List.of(new AgentLoad(11L, 0, null)));
        when(agentLoadRepository.findByGroup(INFRA)).thenReturn(List.of(new AgentLoad(21L, 0, null)));
    }

    @Test
    @DisplayName("ИИ выше порога: категория и приоритет из ИИ, подсказка APPLIED, метод AI")
    void route_aiAboveThreshold_appliesSuggestion() {
        Ticket ticket = ticket("Не открывается сайт", "Сайт не открывается с утра", null);
        AiSuggestion suggestion = suggestion(network, Priority.HIGH, "0.900");

        boolean assigned = service.route(ticket, suggestion);

        assertThat(assigned).isTrue();
        assertThat(ticket.getCategory()).isSameAs(network);
        assertThat(ticket.getPriority()).isEqualTo(Priority.HIGH);
        assertThat(ticket.getSupportGroup()).isSameAs(infra);
        assertThat(ticket.getAssignee().getId()).isEqualTo(21L);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(ticket.getAssignedAt()).isEqualTo(NOW);
        assertThat(suggestion.getStatus()).isEqualTo(AiSuggestionStatus.APPLIED);
        assertThat(suggestion.getDecidedAt()).isEqualTo(NOW);
        verify(support).history(eq(ticket), eq(HistoryEventType.AI_APPLIED), isNull(), eq("NETWORK"), isNull(), anyString());
        verify(support).history(eq(ticket), eq(HistoryEventType.CATEGORY_CHANGED), isNull(), eq("NETWORK"), isNull(), eq("Метод: ИИ"));
        verify(support).history(eq(ticket), eq(HistoryEventType.PRIORITY_CHANGED), eq("MEDIUM"), eq("HIGH"), isNull(), eq("Метод: ИИ"));
        verify(support).history(eq(ticket), eq(HistoryEventType.ASSIGNED), isNull(), eq("21"), isNull(), eq("ИИ"));
        verify(slaService).recalculate(ticket, ticket.getCreatedAt());
        verify(events).assigned(ticket, null, "AI", null);
        assertThat(routed("AI")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Уверенность ровно на пороге считается достаточной")
    void route_aiAtThreshold_appliesSuggestion() {
        Ticket ticket = ticket("Тема", "Описание без ключевых слов", null);
        AiSuggestion suggestion = suggestion(network, Priority.MEDIUM, "0.750");

        service.route(ticket, suggestion);

        assertThat(suggestion.getStatus()).isEqualTo(AiSuggestionStatus.APPLIED);
        assertThat(ticket.getCategory()).isSameAs(network);
    }

    @Test
    @DisplayName("ИИ ниже порога: правила, подсказка остаётся PENDING")
    void route_aiBelowThreshold_usesRules() {
        Ticket ticket = ticket("Сброс пароля", "Забыл пароль от портала", null);
        AiSuggestion suggestion = suggestion(network, Priority.CRITICAL, "0.550");

        service.route(ticket, suggestion);

        assertThat(suggestion.getStatus()).isEqualTo(AiSuggestionStatus.PENDING);
        assertThat(suggestion.getDecidedAt()).isNull();
        assertThat(ticket.getCategory()).isSameAs(access);
        assertThat(ticket.getPriority()).isEqualTo(Priority.MEDIUM);
        assertThat(ticket.getSupportGroup()).isSameAs(firstLine);
        assertThat(ticket.getAssignee().getId()).isEqualTo(11L);
        verify(support, never()).history(any(), eq(HistoryEventType.AI_APPLIED), any(), any(), any(), any());
        verify(support).history(eq(ticket), eq(HistoryEventType.ASSIGNED), isNull(), eq("11"), isNull(), eq("правила"));
        verify(events).assigned(ticket, null, "RULES", null);
        assertThat(routed("RULES")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Результат ИИ FAILED или отсутствует: правила")
    void route_aiFailedOrMissing_usesRules() {
        Ticket failed = ticket("VPN", "Срочно почините vpn", null);
        AiSuggestion suggestion = new AiSuggestion();
        suggestion.setType(AiSuggestionType.CLASSIFICATION);
        suggestion.setStatus(AiSuggestionStatus.FAILED);
        Ticket missing = ticket("Вопрос", "У меня вопрос по работе портала", null);

        service.route(failed, suggestion);
        service.route(missing, null);

        assertThat(suggestion.getStatus()).isEqualTo(AiSuggestionStatus.FAILED);
        assertThat(failed.getCategory()).isSameAs(network);
        assertThat(failed.getPriority()).isEqualTo(Priority.HIGH);
        assertThat(missing.getCategory()).isSameAs(general);
        assertThat(routed("RULES")).isEqualTo(2.0);
    }

    @Test
    @DisplayName("ИИ предложил неактивную категорию: правила")
    void route_aiInactiveCategory_usesRules() {
        Category archived = category(5, "SOFTWARE", infra, false);
        Ticket ticket = ticket("Пароль", "Не подходит пароль", null);
        AiSuggestion suggestion = suggestion(archived, Priority.HIGH, "0.990");

        service.route(ticket, suggestion);

        assertThat(suggestion.getStatus()).isEqualTo(AiSuggestionStatus.PENDING);
        assertThat(ticket.getCategory()).isSameAs(access);
    }

    @Test
    @DisplayName("Правила без совпадений оставляют категорию, указанную клиентом")
    void route_rulesWithoutMatch_keepsClientHint() {
        Ticket ticket = ticket("Странное", "Что-то случилось на рабочем месте", network);
        ticket.setSupportGroup(infra);

        service.route(ticket, null);

        assertThat(ticket.getCategory()).isSameAs(network);
        assertThat(ticket.getAssignee().getId()).isEqualTo(21L);
        verify(support, never()).history(any(), eq(HistoryEventType.CATEGORY_CHANGED), any(), any(), any(), any());
        verify(support, never()).history(any(), eq(HistoryEventType.PRIORITY_CHANGED), any(), any(), any(), any());
        verify(slaService, never()).recalculate(any(), any());
    }

    @Test
    @DisplayName("Назначается наименее загруженный агент группы")
    void assign_choosesLeastLoadedAgent() {
        when(agentLoadRepository.findByGroup(FIRST_LINE)).thenReturn(List.of(
                new AgentLoad(11L, 4, NOW.minusSeconds(100)),
                new AgentLoad(12L, 1, NOW.minusSeconds(10)),
                new AgentLoad(13L, 2, NOW.minusSeconds(500))));
        Ticket ticket = ticket("Пароль", "Сбросьте пароль", null);

        service.route(ticket, null);

        assertThat(ticket.getAssignee().getId()).isEqualTo(12L);
    }

    @Test
    @DisplayName("Равная нагрузка: кто давнее получал обращение, затем меньший id")
    void assign_tieBreakers() {
        when(agentLoadRepository.findByGroup(FIRST_LINE)).thenReturn(List.of(
                new AgentLoad(11L, 2, NOW.minusSeconds(10)),
                new AgentLoad(12L, 2, NOW.minusSeconds(900)),
                new AgentLoad(13L, 2, NOW.minusSeconds(900))));
        Ticket ticket = ticket("Пароль", "Сбросьте пароль", null);

        service.route(ticket, null);

        assertThat(ticket.getAssignee().getId()).isEqualTo(12L);
    }

    @Test
    @DisplayName("Перегрузка: обращение остаётся NEW в группе, руководители уведомлены один раз на пару")
    void assign_overload_keepsNewAndNotifiesOnce() {
        when(settings.getInt("routing.max_active_tickets_per_agent")).thenReturn(3);
        when(agentLoadRepository.findByGroup(FIRST_LINE)).thenReturn(List.of(
                new AgentLoad(11L, 3, NOW), new AgentLoad(12L, 7, NOW)));
        Ticket ticket = ticket("Пароль", "Сбросьте пароль", null);

        boolean first = service.route(ticket, null);
        boolean second = service.assignWithinGroup(ticket, RoutingMethod.RULES, null);

        assertThat(first).isFalse();
        assertThat(second).isFalse();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.NEW);
        assertThat(ticket.getAssignee()).isNull();
        assertThat(ticket.getSupportGroup()).isSameAs(firstLine);
        assertThat(ticket.getCategory()).isSameAs(access);
        ArgumentCaptor<UUID> eventId = ArgumentCaptor.forClass(UUID.class);
        verify(notifications, times(2)).notify(eq(List.of(900L)), eq(ticket.getId()),
                eq(NotificationType.TICKET_ESCALATED), anyString(), anyString(), eventId.capture());
        // Идентификатор события детерминированный: уникальность (событие, получатель) в БД оставит одно уведомление.
        assertThat(eventId.getAllValues().get(0))
                .isEqualTo(eventId.getAllValues().get(1))
                .isEqualTo(UUID.nameUUIDFromBytes("overload:77:1".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        verify(events, never()).assigned(any(), any(), any(), any());
        assertThat(meters.find(RoutingService.ROUTED_COUNTER).counter()).isNull();
    }

    @Test
    @DisplayName("В группе нет кандидатов (заблокированные и не-агенты отсеяны запросом): обращение остаётся NEW")
    void assign_noCandidates_keepsNew() {
        when(agentLoadRepository.findByGroup(FIRST_LINE)).thenReturn(List.of());
        Ticket ticket = ticket("Пароль", "Сбросьте пароль", null);

        assertThat(service.route(ticket, null)).isFalse();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.NEW);
        verify(users, never()).require(anyLong());
    }

    @Test
    @DisplayName("Эскалированное обращение не меняет группу по категории")
    void route_escalatedTicket_keepsGroup() {
        Ticket ticket = ticket("Пароль", "Сбросьте пароль", null);
        ticket.setSupportGroup(infra);
        ticket.setEscalationLevel((short) 1);

        service.route(ticket, suggestion(access, Priority.MEDIUM, "0.950"));

        assertThat(ticket.getCategory()).isSameAs(access);
        assertThat(ticket.getSupportGroup()).isSameAs(infra);
        assertThat(ticket.getAssignee().getId()).isEqualTo(21L);
    }

    @Test
    @DisplayName("Смена категории у назначенного обращения: новая группа и новый исполнитель без эскалации")
    void reclassify_assignedTicket_movesToNewGroup() {
        Ticket ticket = ticket("Пароль", "Сбросьте пароль", access);
        ticket.setSupportGroup(firstLine);
        ticket.setAssignee(user(11L));
        ticket.setStatus(TicketStatus.ASSIGNED);

        boolean changed = service.reclassify(ticket, network, null, 11L, "Это сетевая проблема");

        assertThat(changed).isTrue();
        assertThat(ticket.getCategory()).isSameAs(network);
        assertThat(ticket.getSupportGroup()).isSameAs(infra);
        assertThat(ticket.getAssignee().getId()).isEqualTo(21L);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(ticket.getEscalationLevel()).isZero();
        verify(events).statusChanged(ticket, TicketStatus.ASSIGNED, RoutingService.RECLASSIFY_ACTION, 11L);
        verify(events).assigned(ticket, 11L, "RULES", null);
    }

    @Test
    @DisplayName("Смена категории у обращения в работе меняет только категорию и приоритет")
    void reclassify_inProgressTicket_keepsGroupAndAssignee() {
        Ticket ticket = ticket("Пароль", "Сбросьте пароль", access);
        ticket.setSupportGroup(firstLine);
        ticket.setAssignee(user(11L));
        ticket.setStatus(TicketStatus.IN_PROGRESS);

        boolean changed = service.reclassify(ticket, network, Priority.HIGH, 11L, "Уточнение");

        assertThat(changed).isTrue();
        assertThat(ticket.getCategory()).isSameAs(network);
        assertThat(ticket.getPriority()).isEqualTo(Priority.HIGH);
        assertThat(ticket.getSupportGroup()).isSameAs(firstLine);
        assertThat(ticket.getAssignee().getId()).isEqualTo(11L);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        verify(slaService).recalculate(ticket, ticket.getCreatedAt());
        verifyNoInteractions(agentLoadRepository);
    }

    @Test
    @DisplayName("Та же категория и тот же приоритет — изменений нет")
    void reclassify_sameValues_returnsFalse() {
        Ticket ticket = ticket("Пароль", "Сбросьте пароль", access);
        ticket.setSupportGroup(firstLine);

        assertThat(service.reclassify(ticket, access, Priority.MEDIUM, 11L, "Без изменений")).isFalse();
        verifyNoInteractions(support);
    }

    private double routed(String method) {
        return meters.get(RoutingService.ROUTED_COUNTER).tag("method", method).counter().count();
    }

    private Ticket ticket(String subject, String description, Category hint) {
        Ticket ticket = new Ticket();
        ticket.setId(77L);
        ticket.setNumber("TF-000077");
        ticket.setSubject(subject);
        ticket.setDescription(description);
        ticket.setStatus(TicketStatus.NEW);
        ticket.setPriority(Priority.MEDIUM);
        ticket.setClient(user(500L));
        ticket.setCategory(hint);
        ticket.setCreatedAt(NOW.minusSeconds(30));
        return ticket;
    }

    private static AiSuggestion suggestion(Category category, Priority priority, String confidence) {
        AiSuggestion suggestion = new AiSuggestion();
        suggestion.setType(AiSuggestionType.CLASSIFICATION);
        suggestion.setStatus(AiSuggestionStatus.PENDING);
        suggestion.setSuggestedCategory(category);
        suggestion.setSuggestedPriority(priority);
        suggestion.setConfidence(new BigDecimal(confidence));
        return suggestion;
    }

    private static SupportGroup group(long id, String name) {
        SupportGroup group = new SupportGroup();
        group.setId(id);
        group.setName(name);
        return group;
    }

    private static Category category(long id, String code, SupportGroup group, boolean active) {
        Category category = new Category();
        category.setId(id);
        category.setCode(code);
        category.setName(code);
        category.setDefaultGroup(group);
        category.setActive(active);
        return category;
    }

    private static UserAccount user(Long id) {
        UserAccount user = new UserAccount();
        user.setId(id);
        user.setFullName("Пользователь " + id);
        return user;
    }
}
