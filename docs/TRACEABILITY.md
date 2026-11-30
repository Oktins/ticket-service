# Трассировка требований TicketFlow

Пути API приведены относительно `/api/v1`, кроме экранов интерфейса.

## Функциональные требования

| ID | Реализация | Проверка |
|---|---|---|
| FR-01 | AuthService, RegisterPage | AuthFlowIT, authForms.test.tsx |
| FR-02 | AuthService, JwtService, LoginPage | AuthFlowIT, e2e/access.spec.ts |
| FR-03 | AuthService, api/client.ts | RefreshTokenServiceTest, e2e/access.spec.ts |
| FR-04 | AssistantService, KnowledgeSearchService, AssistantBlock | AssistantApiIT, KnowledgeSearchIT |
| FR-05 | AssistantService, NewTicketPage | AssistantApiIT, AssistantBlock.test.tsx |
| FR-06 | TicketService, NewTicketPage | TicketLifecycleIT, e2e/lifecycle.spec.ts |
| FR-07 | SlaCalculator, SlaService, BusinessCalendarService | SlaCalculatorTest, SlaServiceTest, TicketLifecycleIT |
| FR-08 | TicketSpecifications, TicketsPage | TicketQueryIT |
| FR-09 | TicketService, TicketAccessService, TicketPage | TicketAccessIT, e2e/lifecycle.spec.ts |
| FR-10 | TicketService, CommentBox | TicketLifecycleIT, e2e/lifecycle.spec.ts |
| FR-11 | TicketStateMachine, TicketService | TicketLifecycleIT, TicketStateMachineTest |
| FR-12 | TicketService, TicketActions | TicketLifecycleIT, e2e/lifecycle.spec.ts |
| FR-13 | TicketSpecifications, QueuePage | TicketQueryIT, QueuePage.test.tsx |
| FR-14 | TicketAccessService, TicketStateMachine, TicketService | TicketLifecycleIT, TicketRoutingIT |
| FR-15 | TicketStateMachine, TicketService | TicketStateMachineTest, TicketLifecycleIT |
| FR-16 | SlaService, SlaCalculator | SlaServiceTest, TicketLifecycleIT |
| FR-17 | TicketService, CommentBox | TicketAccessIT |
| FR-18 | AiSuggestionService, AiPanel, RoutingService | AiDecisionIT, AiPanel.test.tsx |
| FR-19 | AiSuggestionService, CommentBox, AssistController | ReplyDraftIT, CommentBox.test.tsx, e2e/lifecycle.spec.ts |
| FR-20 | TicketService, RoutingService | TicketRoutingIT, e2e/lifecycle.spec.ts |
| FR-21 | KnowledgeService, KnowledgeController, KnowledgeEditorPage | KnowledgeArticleIT, e2e/knowledge.spec.ts |
| FR-22 | ReportRepository, ReportService, DashboardPage | ReportQueriesIT, e2e/supervisor.spec.ts |
| FR-23 | TicketService, TicketActions | TicketAssignIT, e2e/lifecycle.spec.ts |
| FR-24 | ReportRepository, ReportService, ReportCsv, ReportsPage | ReportQueriesIT, e2e/supervisor.spec.ts, Newman |
| FR-25 | AdminUserController, UsersPage | UserAdminIT, e2e/lifecycle.spec.ts |
| FR-26 | CatalogAdminService, SlaService | CatalogAdminIT, e2e/lifecycle.spec.ts |
| FR-27 | BusinessCalendarService, IsDayOffClient, CalendarPage | CalendarSyncIT |
| FR-28 | SettingsService, SettingsPage | Экран в e2e/lifecycle.spec.ts |
| FR-29 | RoutingService, RuleBasedClassifier, AgentSelector, ClassificationService | TicketRoutingIT, RulesRoutingIT, ClassificationIT |
| FR-30 | SlaMonitorJob, SlaMonitorService, TicketEventPublisher | AutomationIT |
| FR-31 | TicketEventsListener, NotificationService, TelegramNotifications | NotificationApiIT, TelegramNotifierTest, NotificationBell.test.tsx |
| FR-32 | AutoCloseJob, TicketService, SlaCalculator | AutomationIT |

## Варианты использования

| ID | Сценарий | Экран или интерфейс |
|---|---|---|
| UC-01 | Зарегистрироваться и войти в систему | Вход и регистрация, `/api/v1/auth/*` |
| UC-02 | Получить ответ ИИ-ассистента по базе знаний до создания обращения | Новое обращение, `POST /assistant/ask` |
| UC-03 | Создать обращение | Новое обращение, `POST /tickets` |
| UC-04 | Отслеживать свои обращения | Мои обращения, `GET /tickets` |
| UC-05 | Вести переписку по обращению | Переписка карточки, `POST /tickets/{id}/comments` |
| UC-06 | Подтвердить решение или переоткрыть обращение | Карточка клиента, переходы CLOSE и REOPEN |
| UC-07 | Оценить качество обслуживания | Карточка клиента, оценка |
| UC-08 | Работать с очередью обращений | Очередь агента, `GET /tickets?scope=group` |
| UC-09 | Взять обращение в работу | Карточка агента, `POST /tickets/{id}/take` |
| UC-10 | Изменить статус обращения | Действия в карточке, `POST /tickets/{id}/transitions` |
| UC-11 | Принять или скорректировать ИИ-классификацию | ИИ-панель, `POST /ai-suggestions/{id}/decision` |
| UC-12 | Сгенерировать ИИ-черновик ответа | Переписка агента, `POST /tickets/{id}/ai/reply-draft` |
| UC-13 | Эскалировать обращение в другую группу | Карточка агента, `POST /tickets/{id}/escalate` |
| UC-14 | Вести статьи базы знаний | База знаний, `/kb/articles` |
| UC-15 | Контролировать соблюдение SLA | Дашборд, `GET /dashboard/sla` |
| UC-16 | Перераспределить обращения | Очередь руководителя, `POST /tickets/{id}/assign` |
| UC-17 | Сформировать отчёты и экспортировать их | Отчёты, `GET /reports/{code}` и экспорт |
| UC-18 | Управлять пользователями и ролями | Пользователи, `/admin/users` |
| UC-19 | Управлять справочниками (группы, категории, SLA) | Группы, категории и SLA-политики в админке |
| UC-20 | Синхронизировать производственный календарь и настроить интеграции | Календарь и настройки в админке |
| UC-21 | Автоматически классифицировать и маршрутизировать обращение | Kafka, очередь и карточка обращения |
| UC-22 | Автоматически контролировать SLA и эскалировать | Дашборд SLA, история обращения |
| UC-23 | Уведомлять участников | Колокольчик, Telegram-чат группы |
| UC-24 | Автоматически закрывать решённые обращения | Карточка обращения, системный комментарий и уведомление |
