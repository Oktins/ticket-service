package by.ticketflow.ticket.routing;

import by.ticketflow.contracts.AiAnalysisCompleted;
import by.ticketflow.contracts.AiAnalysisRequested;
import by.ticketflow.contracts.EventEnvelope;
import by.ticketflow.contracts.EventJson;
import by.ticketflow.contracts.EventTypes;
import by.ticketflow.contracts.Topics;
import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.common.domain.HistoryEventType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.notification.domain.Notification;
import by.ticketflow.ticket.notification.domain.NotificationType;
import by.ticketflow.ticket.outbox.domain.OutboxEvent;
import by.ticketflow.ticket.outbox.domain.OutboxStatus;
import by.ticketflow.ticket.routing.infrastructure.RoutingFallbackJob;
import by.ticketflow.ticket.support.MutableClock;
import by.ticketflow.ticket.support.RoutingTestSupport;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.domain.TicketHistory;
import by.ticketflow.ticket.user.domain.UserAccount;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Сквозной сценарий SPEC §7.5 на backend: создание → outbox → Kafka → результат ИИ → алгоритм 1 → уведомления.
 * ИИ-сервис заменён тестовым продюсером сообщений {@code AiAnalysisCompleted}.
 */
class TicketRoutingIT extends RoutingTestSupport {

    @Autowired
    private RoutingFallbackJob fallbackJob;
    @Autowired
    private MeterRegistry meters;

    @Test
    @DisplayName("Создание пишет события в outbox, а публикатор отправляет запрос на анализ в Kafka")
    void create_publishesAnalysisRequest() throws Exception {
        UserAccount client = createUser(UserRole.CLIENT);
        long id = createTicket(login(client.getEmail()),
                "Не приходят письма", "С утра не приходят письма от коллег, проверьте ящик.", categoryId("EMAIL"));

        List<OutboxEvent> recorded = outboxRepository.findByAggregateIdOrderByCreatedAtAsc(id);
        assertThat(recorded).extracting(OutboxEvent::getEventType)
                .containsExactlyInAnyOrder(EventTypes.TICKET_CREATED, EventTypes.AI_ANALYSIS_REQUESTED);
        assertThat(recorded).extracting(OutboxEvent::getTopic)
                .containsExactlyInAnyOrder(Topics.TICKET_EVENTS, Topics.AI_ANALYSIS_REQUESTED);

        EventEnvelope<AiAnalysisRequested> envelope = awaitRequest(id);
        OutboxEvent request = recorded.stream()
                .filter(event -> event.getEventType().equals(EventTypes.AI_ANALYSIS_REQUESTED)).findFirst().orElseThrow();
        assertThat(envelope.eventId()).isEqualTo(request.getId());
        assertThat(envelope.eventType()).isEqualTo(EventTypes.AI_ANALYSIS_REQUESTED);
        assertThat(envelope.version()).isEqualTo(1);
        assertThat(envelope.occurredAt()).isEqualTo(MutableClock.INSTANCE.instant());
        AiAnalysisRequested payload = envelope.payload();
        assertThat(payload.number()).isEqualTo(ticket(id).getNumber());
        assertThat(payload.subject()).isEqualTo("Не приходят письма");
        assertThat(payload.description()).isEqualTo("С утра не приходят письма от коллег, проверьте ящик.");
        assertThat(payload.priorities()).containsExactly("LOW", "MEDIUM", "HIGH", "CRITICAL");
        // В запрос попадают только активные категории (другой тест этого набора деактивирует GENERAL).
        assertThat(payload.categories()).extracting(AiAnalysisRequested.CategoryRef::code)
                .contains("ACCESS", "NETWORK", "EMAIL")
                .containsExactlyInAnyOrderElementsOf(categoryRepository.findByActiveTrueOrderByNameAsc().stream()
                        .map(category -> category.getCode()).toList());
        assertThat(payload.categories()).allSatisfy(category -> {
            assertThat(category.id()).isNotNull();
            assertThat(category.name()).isNotBlank();
        });
        assertThat(payload.categories().stream().filter(category -> category.code().equals("EMAIL")).findFirst())
                .hasValueSatisfying(category -> assertThat(category.description()).contains("писем"));

        await().atMost(WAIT).untilAsserted(() ->
                assertThat(outboxRepository.findByAggregateIdOrderByCreatedAtAsc(id))
                        .allSatisfy(event -> {
                            assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
                            assertThat(event.getPublishedAt()).isNotNull();
                        }));
        assertThat(ticket(id).getStatus()).isEqualTo(TicketStatus.NEW);
    }

    @Test
    @DisplayName("Уверенный результат ИИ: обращение назначено, подсказка APPLIED, история и уведомления; повтор ничего не меняет")
    void aiResult_aboveThreshold_routesTicketOnce() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount agent = createUser(UserRole.AGENT);
        join(agent, scope.group().getName());
        long id = createTicket(login(client.getEmail()), "Неясная проблема", "Что-то перестало работать после обеда.", null);
        assertThat(ticket(id).getSupportGroup()).isNull();

        EventEnvelope<AiAnalysisCompleted> envelope = EventEnvelope.of(
                EventTypes.AI_ANALYSIS_COMPLETED, MutableClock.INSTANCE.instant(), success(id, scope.categoryId(), "HIGH", 0.91));
        send(envelope);
        awaitAssigned(id);

        Ticket routed = ticket(id);
        assertThat(routed.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(routed.getAssignee().getId()).isEqualTo(agent.getId());
        assertThat(routed.getCategory().getId()).isEqualTo(scope.categoryId());
        assertThat(routed.getSupportGroup().getId()).isEqualTo(scope.group().getId());
        assertThat(routed.getPriority()).isEqualTo(Priority.HIGH);
        assertThat(routed.getSlaPolicy().getPriority()).isEqualTo(Priority.HIGH);
        assertThat(routed.getAssignedAt()).isNotNull();

        List<AiSuggestion> suggestions = suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id);
        assertThat(suggestions).hasSize(1);
        AiSuggestion suggestion = suggestions.getFirst();
        assertThat(suggestion.getStatus()).isEqualTo(AiSuggestionStatus.APPLIED);
        assertThat(suggestion.getSourceEventId()).isEqualTo(envelope.eventId());
        assertThat(suggestion.getConfidence()).isEqualByComparingTo("0.910");
        assertThat(suggestion.getProvider()).isEqualTo("mock");
        assertThat(suggestion.getModel()).isEqualTo("mock-keywords-v1");
        assertThat(suggestion.getLatencyMs()).isEqualTo(412);
        assertThat(suggestion.getPromptTokens()).isEqualTo(120);
        assertThat(suggestion.getCompletionTokens()).isEqualTo(30);
        assertThat(suggestion.getSummary()).isEqualTo("Краткое содержание обращения");

        List<TicketHistory> history = historyRepository.findByTicketIdOrderByCreatedAtAsc(id);
        assertThat(history).extracting(TicketHistory::getEventType).contains(
                HistoryEventType.CREATED, HistoryEventType.AI_APPLIED, HistoryEventType.CATEGORY_CHANGED,
                HistoryEventType.PRIORITY_CHANGED, HistoryEventType.STATUS_CHANGED, HistoryEventType.ASSIGNED);
        TicketHistory assigned = history.stream()
                .filter(event -> event.getEventType() == HistoryEventType.ASSIGNED).findFirst().orElseThrow();
        assertThat(assigned.getNewValue()).isEqualTo(Long.toString(agent.getId()));
        assertThat(assigned.getComment()).isEqualTo("ИИ");
        assertThat(assigned.getActorId()).isNull();

        assertThat(outboxRepository.findByAggregateIdOrderByCreatedAtAsc(id)).extracting(OutboxEvent::getEventType)
                .contains(EventTypes.TICKET_ASSIGNED, EventTypes.TICKET_STATUS_CHANGED);

        await().atMost(WAIT).untilAsserted(() -> {
            List<Notification> notifications = notificationRepository.findByTicketIdOrderByIdAsc(id);
            assertThat(notifications).anySatisfy(notification -> {
                assertThat(notification.getRecipientId()).isEqualTo(agent.getId());
                assertThat(notification.getType()).isEqualTo(NotificationType.TICKET_ASSIGNED);
                assertThat(notification.getTitle()).isEqualTo(routed.getNumber() + ": назначено вам");
            });
            assertThat(notifications).anySatisfy(notification -> {
                assertThat(notification.getRecipientId()).isEqualTo(client.getId());
                assertThat(notification.getType()).isEqualTo(NotificationType.TICKET_ASSIGNED);
            });
            assertThat(notifications).anySatisfy(notification -> {
                assertThat(notification.getRecipientId()).isEqualTo(client.getId());
                assertThat(notification.getType()).isEqualTo(NotificationType.TICKET_CREATED);
            });
        });
        assertThat(meters.get("tickets.routed").tag("method", "AI").counter().count()).isGreaterThanOrEqualTo(1.0);

        // Повтор того же сообщения, затем другое сообщение по тому же обращению как барьер обработки.
        int historyBefore = history.size();
        send(envelope);
        sendAiResult(success(id, scope.categoryId(), "LOW", 0.99));
        await().atMost(WAIT).untilAsserted(() ->
                assertThat(suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id)).hasSize(2));

        List<AiSuggestion> after = suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id);
        assertThat(after).extracting(AiSuggestion::getSourceEventId).doesNotHaveDuplicates();
        assertThat(after.get(0).getStatus()).isEqualTo(AiSuggestionStatus.APPLIED);
        // Обращение уже назначено: вторая подсказка ждёт решения агента и ничего не меняет.
        assertThat(after.get(1).getStatus()).isEqualTo(AiSuggestionStatus.PENDING);
        assertThat(historyRepository.findByTicketIdOrderByCreatedAtAsc(id)).hasSize(historyBefore);
        Ticket unchanged = ticket(id);
        assertThat(unchanged.getAssignee().getId()).isEqualTo(agent.getId());
        assertThat(unchanged.getPriority()).isEqualTo(Priority.HIGH);
        assertThat(unchanged.getVersion()).isEqualTo(routed.getVersion());
    }

    @Test
    @DisplayName("Результат ИИ ниже порога: маршрутизация по правилам, подсказка остаётся PENDING")
    void aiResult_belowThreshold_routesByRules() throws Exception {
        Scope aiChoice = newScope();
        Scope rulesChoice = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount aiAgent = createUser(UserRole.AGENT);
        UserAccount rulesAgent = createUser(UserRole.AGENT);
        join(aiAgent, aiChoice.group().getName());
        join(rulesAgent, rulesChoice.group().getName());
        long id = createTicket(login(client.getEmail()),
                "Срочно: " + rulesChoice.keyword(), "Сломался " + rulesChoice.keyword() + ", работа стоит.", null);

        sendAiResult(success(id, aiChoice.categoryId(), "LOW", 0.55));
        awaitAssigned(id);

        Ticket routed = ticket(id);
        assertThat(routed.getAssignee().getId()).isEqualTo(rulesAgent.getId());
        assertThat(routed.getCategory().getId()).isEqualTo(rulesChoice.categoryId());
        assertThat(routed.getSupportGroup().getId()).isEqualTo(rulesChoice.group().getId());
        assertThat(routed.getPriority()).isEqualTo(Priority.HIGH);
        assertThat(suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id))
                .singleElement()
                .satisfies(suggestion -> {
                    assertThat(suggestion.getStatus()).isEqualTo(AiSuggestionStatus.PENDING);
                    assertThat(suggestion.getSuggestedCategory().getId()).isEqualTo(aiChoice.categoryId());
                    assertThat(suggestion.getDecidedAt()).isNull();
                });
        List<TicketHistory> history = historyRepository.findByTicketIdOrderByCreatedAtAsc(id);
        assertThat(history).extracting(TicketHistory::getEventType).doesNotContain(HistoryEventType.AI_APPLIED);
        assertThat(history).filteredOn(event -> event.getEventType() == HistoryEventType.ASSIGNED)
                .singleElement().extracting(TicketHistory::getComment).isEqualTo("правила");
    }

    @Test
    @DisplayName("Результат ИИ FAILED: подсказка FAILED, маршрутизация по правилам и подсказке клиента")
    void aiResult_failed_routesByRules() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount agent = createUser(UserRole.AGENT);
        join(agent, scope.group().getName());
        long id = createTicket(login(client.getEmail()), "Непонятная ситуация", "Опишу подробности позже, пока просто фиксирую.", scope.categoryId());

        sendAiResult(failed(id));
        awaitAssigned(id);

        assertThat(ticket(id).getAssignee().getId()).isEqualTo(agent.getId());
        assertThat(ticket(id).getCategory().getId()).isEqualTo(scope.categoryId());
        assertThat(suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id))
                .singleElement()
                .satisfies(suggestion -> {
                    assertThat(suggestion.getStatus()).isEqualTo(AiSuggestionStatus.FAILED);
                    assertThat(suggestion.getErrorMessage()).isEqualTo("LLM ответил HTTP 503");
                    assertThat(suggestion.getProvider()).isEqualTo("openrouter");
                });
    }

    @Test
    @DisplayName("Агент взял обращение раньше ответа ИИ: подсказка PENDING, исполнитель не меняется")
    void aiResult_afterTake_keepsAssignee() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount first = createUser(UserRole.AGENT);
        UserAccount taker = createUser(UserRole.AGENT);
        join(first, scope.group().getName());
        join(taker, scope.group().getName());
        long id = createTicket(login(client.getEmail()), "Вопрос по настройке", "Нужна помощь с настройкой рабочего места.", scope.categoryId());
        mockMvc.perform(post("/api/v1/tickets/" + id + "/take")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(taker.getEmail())))
                .andExpect(status().isOk());

        sendAiResult(success(id, scope.categoryId(), "CRITICAL", 0.99));
        await().atMost(WAIT).untilAsserted(() ->
                assertThat(suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id)).hasSize(1));

        assertThat(suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id).getFirst().getStatus())
                .isEqualTo(AiSuggestionStatus.PENDING);
        assertThat(ticket(id).getAssignee().getId()).isEqualTo(taker.getId());
        assertThat(ticket(id).getPriority()).isEqualTo(Priority.MEDIUM);
    }

    @Test
    @DisplayName("Ответа ИИ нет: по истечении таймаута обращение назначает резервная джоба")
    void noAiResult_fallbackJobRoutesByRules() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount agent = createUser(UserRole.AGENT);
        join(agent, scope.group().getName());
        long id = createTicket(login(client.getEmail()),
                "Проблема: " + scope.keyword(), "Перестал работать " + scope.keyword() + " у одного сотрудника.", null);
        double before = routedByRules();

        // Таймаут ожидания ИИ ещё не истёк: джоба обращение не трогает.
        fallbackJob.run();
        assertThat(ticket(id).getAssignee()).isNull();

        MutableClock.INSTANCE.plus(Duration.ofSeconds(settings.getInt("ai.analysis_timeout_seconds") + 1));
        fallbackJob.run();

        Ticket routed = ticket(id);
        assertThat(routed.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(routed.getAssignee().getId()).isEqualTo(agent.getId());
        assertThat(routed.getCategory().getId()).isEqualTo(scope.categoryId());
        assertThat(suggestionRepository.findByTicket_IdOrderByCreatedAtAsc(id)).isEmpty();
        assertThat(routedByRules() - before).isGreaterThanOrEqualTo(1.0);
    }

    @Test
    @DisplayName("Заблокированный агент и руководитель группы обращений не получают; выбирается наименее загруженный")
    void routing_skipsBlockedAndNonAgents_prefersLeastLoaded() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount blocked = createUser(UserRole.AGENT);
        UserAccount supervisor = createUser(UserRole.SUPERVISOR);
        UserAccount busy = createUser(UserRole.AGENT);
        UserAccount free = createUser(UserRole.AGENT);
        for (UserAccount member : List.of(blocked, supervisor, busy, free)) {
            join(member, scope.group().getName());
        }
        blocked.setStatus(UserStatus.BLOCKED);
        userRepository.save(blocked);
        String token = login(client.getEmail());

        long first = createTicket(token, "Первое: " + scope.keyword(), "Первое обращение про " + scope.keyword() + ".", null);
        sendAiResult(failed(first));
        awaitAssigned(first);
        long second = createTicket(token, "Второе: " + scope.keyword(), "Второе обращение про " + scope.keyword() + ".", null);
        sendAiResult(failed(second));
        awaitAssigned(second);

        // Нагрузка равна и никто ещё не получал обращений: первым идёт агент с меньшим id, вторым — другой.
        assertThat(ticket(first).getAssignee().getId()).isEqualTo(busy.getId());
        assertThat(ticket(second).getAssignee().getId()).isEqualTo(free.getId());
    }

    @Test
    @DisplayName("Перегрузка группы: обращение остаётся NEW, руководитель получает ровно одно уведомление")
    void routing_overload_keepsNewAndNotifiesOnce() throws Exception {
        Scope scope = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount supervisor = createUser(UserRole.SUPERVISOR);
        join(supervisor, scope.group().getName());
        long id = createTicket(login(client.getEmail()),
                "Некому взять: " + scope.keyword(), "В группе нет агентов, а " + scope.keyword() + " сломан.", null);

        MutableClock.INSTANCE.plus(Duration.ofSeconds(settings.getInt("ai.analysis_timeout_seconds") + 1));
        fallbackJob.run();
        fallbackJob.run();

        Ticket waiting = ticket(id);
        assertThat(waiting.getStatus()).isEqualTo(TicketStatus.NEW);
        assertThat(waiting.getAssignee()).isNull();
        assertThat(waiting.getSupportGroup().getId()).isEqualTo(scope.group().getId());
        assertThat(waiting.getCategory().getId()).isEqualTo(scope.categoryId());
        assertThat(notificationRepository.findByTicketIdOrderByIdAsc(id))
                .filteredOn(notification -> notification.getRecipientId().equals(supervisor.getId()))
                .singleElement()
                .satisfies(notification -> {
                    assertThat(notification.getType()).isEqualTo(NotificationType.TICKET_ESCALATED);
                    assertThat(notification.getTitle()).isEqualTo(waiting.getNumber() + ": нет свободных агентов");
                });

        // Агент появился: следующая попытка джобы назначает обращение без повторной классификации.
        UserAccount agent = createUser(UserRole.AGENT);
        join(agent, scope.group().getName());
        fallbackJob.run();
        assertThat(ticket(id).getAssignee().getId()).isEqualTo(agent.getId());
    }

    @Test
    @DisplayName("Эскалация: исполнитель назначается внутри новой группы, категория не меняется")
    void escalate_assignsWithinNewGroup() throws Exception {
        Scope source = newScope();
        Scope target = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount sourceAgent = createUser(UserRole.AGENT);
        UserAccount targetAgent = createUser(UserRole.AGENT);
        UserAccount targetSupervisor = createUser(UserRole.SUPERVISOR);
        join(sourceAgent, source.group().getName());
        join(targetAgent, target.group().getName());
        join(targetSupervisor, target.group().getName());
        long id = createTicket(login(client.getEmail()),
                "Сложный случай: " + source.keyword(), "Проблема с " + source.keyword() + " требует другой группы.", null);
        sendAiResult(failed(id));
        awaitAssigned(id);
        assertThat(ticket(id).getAssignee().getId()).isEqualTo(sourceAgent.getId());

        mockMvc.perform(post("/api/v1/tickets/" + id + "/escalate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(sourceAgent.getEmail()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"groupId":%d,"reason":"Нужна экспертиза другой группы"}
                                """.formatted(target.group().getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticket.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.ticket.assigneeId").value(targetAgent.getId()));

        Ticket escalated = ticket(id);
        assertThat(escalated.getSupportGroup().getId()).isEqualTo(target.group().getId());
        assertThat(escalated.getCategory().getId()).isEqualTo(source.categoryId());
        assertThat(escalated.getEscalationLevel()).isEqualTo((short) 1);
        assertThat(historyRepository.findByTicketIdOrderByCreatedAtAsc(id))
                .extracting(TicketHistory::getEventType)
                .contains(HistoryEventType.ESCALATED)
                .filteredOn(type -> type == HistoryEventType.ASSIGNED).hasSize(2);
        await().atMost(WAIT).untilAsserted(() -> {
            List<Notification> notifications = notificationRepository.findByTicketIdOrderByIdAsc(id);
            assertThat(notifications).anySatisfy(notification -> {
                assertThat(notification.getRecipientId()).isEqualTo(targetSupervisor.getId());
                assertThat(notification.getType()).isEqualTo(NotificationType.TICKET_ESCALATED);
            });
            assertThat(notifications).anySatisfy(notification -> {
                assertThat(notification.getRecipientId()).isEqualTo(targetAgent.getId());
                assertThat(notification.getType()).isEqualTo(NotificationType.TICKET_ASSIGNED);
            });
        });
    }

    @Test
    @DisplayName("Смена категории у назначенного обращения переводит его в группу новой категории")
    void classify_assignedTicket_reroutesToNewGroup() throws Exception {
        Scope source = newScope();
        Scope target = newScope();
        UserAccount client = createUser(UserRole.CLIENT);
        UserAccount sourceAgent = createUser(UserRole.AGENT);
        UserAccount targetAgent = createUser(UserRole.AGENT);
        join(sourceAgent, source.group().getName());
        join(targetAgent, target.group().getName());
        long id = createTicket(login(client.getEmail()),
                "Ошиблись группой: " + source.keyword(), "На самом деле это не про " + source.keyword() + ".", null);
        sendAiResult(failed(id));
        awaitAssigned(id);

        mockMvc.perform(patch("/api/v1/tickets/" + id + "/classification")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(sourceAgent.getEmail()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId":%d,"reason":"Обращение относится к другой категории"}
                                """.formatted(target.categoryId())))
                .andExpect(status().isOk());

        Ticket moved = ticket(id);
        assertThat(moved.getCategory().getId()).isEqualTo(target.categoryId());
        assertThat(moved.getSupportGroup().getId()).isEqualTo(target.group().getId());
        assertThat(moved.getAssignee().getId()).isEqualTo(targetAgent.getId());
        assertThat(moved.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(moved.getEscalationLevel()).isZero();
    }

    private double routedByRules() {
        var counter = meters.find("tickets.routed").tag("method", "RULES").counter();
        return counter == null ? 0.0 : counter.count();
    }

    private EventEnvelope<AiAnalysisRequested> awaitRequest(long ticketId) {
        try (KafkaConsumer<String, String> consumer = consumer()) {
            consumer.subscribe(List.of(Topics.AI_ANALYSIS_REQUESTED));
            List<EventEnvelope<AiAnalysisRequested>> found = new ArrayList<>();
            await().atMost(WAIT).until(() -> {
                consumer.poll(Duration.ofMillis(200)).forEach(record -> {
                    if (Long.toString(ticketId).equals(record.key())) {
                        found.add(EventJson.read(record.value(), AiAnalysisRequested.class));
                    }
                });
                return !found.isEmpty();
            });
            return found.getFirst();
        }
    }
}
