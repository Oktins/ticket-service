# Этап 3 — Kafka, transactional outbox, ИИ-классификация и маршрутизация

> Для Claude Code. Прочитай файл целиком, затем `docs/SPEC.md`: §5, §6.1 (табл. 13, 15, 17, 18), §7.2–7.5, §8 (алгоритм 1), §9, §13, §16 — и последний раздел `docs/DEV_NOTES.md`. Работай блоками A → H по порядку. После каждого блока запускай его проверки и делай отдельный коммит.

## Контекст
Этапы 1–2b дали ядро backend (auth, обращения, SLA, календарь, админка) и SPA. Сейчас обращение после создания остаётся `NEW` без исполнителя: группа ставится только по категории-подсказке клиента. Kafka в ticket-service не подключена, `ai-assistant-service` — пустой каркас с health.

Цель этапа — сквозной сценарий SPEC §7.5 (шаги 1–7) на backend:
1. создание обращения;
2. запись в outbox и публикация в Kafka;
3. ИИ-сервис (mock или OpenRouter) возвращает результат через Kafka;
4. алгоритм 1 выбирает группу и исполнителя;
5. участники получают уведомления в приложении.

Это главный сценарий для защиты. По нему в ПЗ нарисована диаграмма последовательности, поэтому имена классов, топиков и полей — строго по SPEC.

**Рамки.**
- **Делаем:**
  - модуль `contracts` и Kafka в обоих сервисах;
  - outbox и ИИ-классификацию;
  - маршрутизацию (алгоритм 1) с резервом;
  - повторную маршрутизацию при эскалации и смене классификации;
  - модуль уведомлений (backend и API);
  - health и метрики этих частей, тесты.
- **Не делаем на этапе 3b:** синхронные REST-вызовы ИИ (черновик ответа, самообслуживание), решение агента по ИИ-подсказке, ИИ-панель и колокольчик в интерфейсе.
- **Не делаем на этапе 4:** мониторинг SLA, автозакрытие, Telegram, базу знаний.
- **Не делаем на этапе 4b:** отчёты и дашборд.

---

## A. Модуль `contracts` и инфраструктура Kafka

**A1. Модуль `backend/contracts`.**
- Конверт: `EventEnvelope<T>(UUID eventId, String eventType, Instant occurredAt, int version, T payload)`.
- Record-классы payload: `AiAnalysisRequested`, `AiAnalysisCompleted` (поля — SPEC §7.4), а также `TicketCreated`, `TicketAssigned`, `TicketStatusChanged`, `TicketCommentAdded`, `TicketEscalated`, `SlaWarning`, `SlaBreached`.
- Общие поля событий `ticket.events`: `ticketId`, `number`, `clientId`, `groupId`, `assigneeId`, `priority`, `actorId` (null — система).
- Поля по типу события:

| Событие | Дополнительные поля |
|---|---|
| `TicketAssigned` | `previousAssigneeId`; `routingMethod`: `AI`, `RULES`, `TAKE` или `MANUAL` |
| `TicketStatusChanged` | `oldStatus`, `newStatus`, `action` |
| `TicketCommentAdded` | `commentId`, `visibility`, `authorRole` |
| `TicketEscalated` | `fromGroupId`, `toGroupId` |
| `SlaWarning`, `SlaBreached` | `kind`: `FIRST_RESPONSE` или `RESOLUTION`; `dueAt` |

- Тему обращения и тексты в `ticket.events` не класть: уведомлениям они не нужны, а это лишние ПДн в брокере.
- Имена топиков — константы в классе `Topics`.
- Зависимостей на Spring в `contracts` нет.

**A2. Kafka в ticket-service и ai-assistant-service** (`spring-boot-starter-kafka`):
- JSON-сериализация (Jackson 3);
- топики, включая `*.DLT`, создаются бинами `NewTopic`: 3 партиции, RF 1;
- продюсер: `acks=all`, `enable.idempotence=true`;
- `observation-enabled` для `KafkaTemplate` и listener-контейнеров, чтобы `traceId` шёл в заголовках.

**A3. Обработка ошибок потребителей (SPEC §7.4).**
- `DefaultErrorHandler` с `ExponentialBackOff`: 3 повтора (1 → 2 → 4 с), затем `DeadLetterPublishingRecoverer` в `<topic>.DLT`.
- Ошибки десериализации и валидации уходят в DLT сразу (`ErrorHandlingDeserializer`, `addNotRetryableExceptions`).
- Счётчик `kafka_dlt_messages_total{topic}`.

**A4. `docker-compose.yml` и `.env.example`.**
- Оба сервиса получают `KAFKA_BOOTSTRAP_SERVERS` и `depends_on: kafka: condition: service_healthy`.
- ticket-service дополнительно получает `AI_SERVICE_URL=http://ai-assistant-service:8082` и `INTERNAL_API_KEY`.
- ai-assistant-service дополнительно получает `AI_PROVIDER`, `LLM_BASE_URL`, `LLM_API_KEY`, `LLM_MODEL`, `INTERNAL_API_KEY`.
- `.env.example` дополнить с комментариями.

**A5. Health.**
- В ticket-service — `KafkaHealthIndicator` (AdminClient, таймаут 3 с).
- Недоступность ИИ-сервиса не должна делать контейнер ticket-service unhealthy (NFR-04). Healthcheck в compose переключить на группу readiness, в которой только db и kafka.

## B. Transactional outbox (ticket-service, модуль `outbox`)

**B1. `OutboxEventRecorder`** (application) пишет в `outbox_events` в текущей транзакции (`Propagation.MANDATORY`): `id = eventId`, `payload` — JSON конверта.

**B2. Все изменения обращения пишут события через него.** Событие пишется в той же транзакции, что изменение обращения и `ticket_history` (SPEC §5):

| Изменение | Событие |
|---|---|
| создание | `TicketCreated`; если `ai.enabled` — ещё `AiAnalysisRequested` (только активные категории, с описаниями) |
| `TAKE`, `ASSIGN`, маршрутизация | `TicketAssigned` |
| любой переход статуса | `TicketStatusChanged` |
| комментарий | `TicketCommentAdded` |
| эскалация | `TicketEscalated` |

В бизнес-коде нет ни одного прямого вызова `KafkaTemplate`.

**B3. `OutboxPublisher`** (infrastructure, Javadoc на русском).
- Раз в 2 с выбирает до 50 записей `NEW`, у которых наступило время следующей попытки (`FOR UPDATE SKIP LOCKED`).
- Отправляет синхронно: `send(...).get(timeout)`.
- Успех → статус `PUBLISHED`, заполняется `published_at`.
- Ошибка → `attempts + 1`, `last_error`, следующая попытка через `min(2^attempts, 300)` с.
- После 10 попыток → статус `FAILED` и лог уровня ERROR.
- Время следующей попытки — новая колонка `next_attempt_at` (миграция `V4__outbox_next_attempt.sql`, индекс `(status, next_attempt_at)`). Колонку внести в SPEC §6.1, табл. 17.
- Gauge `outbox_pending`.

**B4. Тест `OutboxPublisherTest`** с подменённым продюсером и фиксированным `Clock`:
- успешная отправка;
- ошибка и расчёт задержки;
- перевод в `FAILED` на 10-й попытке.

## C. ai-assistant-service: классификация

Пакеты: `by.ticketflow.ai.{classification, llm, pii, prompt, messaging, config}`. Javadoc на русском у `PiiMasker`, `PromptBuilder`, `LlmResponseParser`.

**C1. `PiiMasker`** заменяет:
- e-mail → `[EMAIL]`;
- телефоны (`+375 …`, `80 …`, международные с `+`) → `[PHONE]`;
- 13–19 цифр подряд, в том числе группами по 4 через пробел или дефис → `[CARD]`.

Не трогает номера обращений `TF-000123`, даты и суммы.

**C2. `PromptBuilder`** (паттерн Builder).
- System prompt на русском по SPEC §9.
- Список категорий в виде `CODE — name: description`.
- Правила приоритета:
  - CRITICAL — массовая авария или полная недоступность сервиса;
  - HIGH — работа сотрудника заблокирована или «срочно»;
  - LOW — консультация, пожелание;
  - остальное — MEDIUM.
- Требование ответить только JSON указанной формы.
- Пользовательское сообщение — замаскированные тема и описание.

**C3. Порт `LlmClient`** (паттерн Strategy) с двумя реализациями.

`OpenAiCompatibleLlmClient`:
- `RestClient`, запрос `POST {LLM_BASE_URL}/chat/completions` с заголовком `Authorization: Bearer`;
- `temperature 0.1`, `response_format: {"type":"json_object"}`, `max_tokens` из настроек;
- таймауты: connect 5 с, read 30 с;
- 2 повтора с backoff 1 → 2 с на 429, 5xx и таймаут;
- `usage` разбирается в число токенов;
- ключ, тела запросов и тела ответов не логируются.

`MockLlmClient` — детерминированный, без сети:
- категория — по встроенному словарю основ слов (по смыслу как `category_keywords`);
- приоритет — по тем же маркерам, что в правилах;
- тональность: «спасибо» → POSITIVE; «безобразие», «сколько можно», «!!!» → NEGATIVE; иначе NEUTRAL;
- `confidence` 0.92 при уверенном совпадении, 0.55 при слабом или нулевом;
- резюме — первое предложение описания, не длиннее 300 символов;
- задержка `ai.mock.latency-ms` (по умолчанию 400).

Так на демо видны оба пути алгоритма 1: автоприменение и «ниже порога». Реализация выбирается переменной `AI_PROVIDER=openrouter|mock`, по умолчанию `mock`.

**C4. `LlmResponseParser`.**
- Извлекает первый JSON-объект из текста, в том числе из блока ```` ```json … ``` ````.
- Проверяет поля:
  - `categoryCode` — из переданного списка;
  - `priority` и `sentiment` — из перечислений;
  - `confidence` — от 0 до 1;
  - `summary` обрезается до 300 символов.
- Невалидный ответ → исключение валидации.

**C5. `ClassificationService`.**
- Цепочка: маскирование → промпт → LLM → разбор.
- При невалидном ответе — 1 повтор запроса.
- При окончательной ошибке → `AiAnalysisCompleted{status: FAILED, errorMessage}` с коротким текстом без ПДн.
- Замеряет `latencyMs`.

**C6. Kafka.**
- Слушатель `ticket.ai-analysis.requested` (group `ai-assistant`) публикует результат в `ticket.ai-analysis.completed`: ключ — ticketId, `requestEventId` — eventId запроса.
- Ошибка LLM — это не DLT, а результат со статусом `FAILED`. В DLT попадают только «ядовитые» сообщения.

**C7. Наблюдаемость.**
- Метрики: `ai_requests_total{type,status,provider}`, `ai_latency_seconds{type}`, `ai_tokens_total{kind}`.
- Structured logging (ECS), как в ticket-service.

## D. ticket-service: результат ИИ и алгоритм 1

**D1. Сущность и репозиторий `AiSuggestion`** (табл. 13) — в модуле `assistant`.

**D2. Слушатель `ticket.ai-analysis.completed`** (group `ticket-routing`).
- Идемпотентен по `source_event_id` = eventId сообщения. Повтор не создаёт вторую запись и не переназначает обращение.
- Сохраняет `ai_suggestions(CLASSIFICATION, PENDING|FAILED)` с provider, model, latency и токенами, затем вызывает `RoutingService`.
- Если обращение уже не `NEW` или уже назначено (агент взял его раньше, чем пришёл ответ ИИ), подсказка сохраняется как `PENDING` для решения агента, а маршрутизация не выполняется.

**D3. `RuleBasedClassifier`** (domain, без Spring, Javadoc) — строго по SPEC §8, шаг 2.
- Уточнение SPEC 1.3: если `max score = 0`, а клиент при создании указал категорию-подсказку, берётся она; иначе `GENERAL`.
- Ключевые слова и категории берутся из кэша справочников.

**D4. `RoutingService`** (application) — шаги 1–9 SPEC §8. В Javadoc описать шаги алгоритма.
- **Нагрузка агентов** — одним запросом Q2 (SPEC §6.5):
  - `group_members ⋈ users ⟕ tickets` с `GROUP BY`;
  - только `role = AGENT` и `status = ACTIVE`;
  - плюс `max(assigned_at)` для разрешения равенства.
- **Нет кандидатов:**
  - обращение остаётся `NEW` в группе;
  - руководители группы получают уведомление о перегрузке один раз на пару (обращение, группа);
  - для этого `source_event_id` детерминированный: UUID v3 от строки `overload:{ticketId}:{groupId}`.
- **История:**
  - `AI_APPLIED`, если категория взята от ИИ;
  - `CATEGORY_CHANGED`, `PRIORITY_CHANGED`;
  - `ASSIGNED`, в `comment` — метод: «ИИ» или «правила».
- **Outbox:** `TicketAssigned{routingMethod}`.
- **Метрика:** `tickets_routed_total{method}`.
- **Транзакции:** всё в одной транзакции; при `ObjectOptimisticLockingFailureException` — 1 повтор.

**D5. Ветка `ai.enabled = false`.** Маршрутизация по правилам выполняется после коммита создания: `@TransactionalEventListener(AFTER_COMMIT)`, в новой транзакции.

**D6. `RoutingFallbackJob`** (раз в 30 с, флаг `routing.fallback.enabled` для тестов).
- Выбирает обращения `NEW` без исполнителя, созданные раньше `now − ai.analysis_timeout_seconds`.
- Нет результата ИИ → классификация по правилам и назначение.
- Категория уже определена → только шаги 4–9.
- Так же подхватываются обращения, оставшиеся без исполнителя из-за перегрузки или после эскалации.

**D7. Эскалация (FR-20).**
- После смены группы в той же транзакции выполняется назначение внутри новой группы (шаги 5–9).
- Категория не меняется.
- Группа по категории не переопределяет эскалированную (`escalation_level > 0`).

**D8. Смена классификации** (`PATCH /tickets/{id}/classification`, FR-18; уточнение SPEC 1.3).

| Статус обращения | Что происходит, если новая категория ведёт в другую группу |
|---|---|
| `NEW`, `ASSIGNED`, не эскалировано вручную | группа меняется, исполнитель сбрасывается, назначение в новой группе (без счёта эскалации) |
| `IN_PROGRESS`, `WAITING_CUSTOMER` | меняются только категория, приоритет и сроки; в другую группу обращение переводит эскалация |

Логику вынести в метод, который этап 3b переиспользует для решения по ИИ-подсказке.

**D9. Создание обращения.** Категория-подсказка клиента по-прежнему сохраняется вместе с группой по ней, чтобы обращение сразу было видно в очереди группы. Окончательное решение принимает алгоритм 1.

## E. Модуль `notification`

**E1. Основа.**
- Сущность `Notification` (табл. 15).
- Слушатель `ticket.events` (group `ticket-notifications`).
- Идемпотентность по `(source_event_id, recipient_id)`: `INSERT … ON CONFLICT DO NOTHING`.

**E2. Получатели** — `NotificationRecipientResolver`, unit-тест на каждое событие. Автора действия никогда не уведомляем.

| Событие | Кому | Тип |
|---|---|---|
| `TicketCreated` | клиенту | `TICKET_CREATED` |
| `TicketAssigned` | новому исполнителю; клиенту — только при первом назначении | `TICKET_ASSIGNED` |
| `TicketStatusChanged` | клиенту, если действие сотрудника или системы; исполнителю, если действие клиента (`REOPEN`, `CANCEL`, `CLOSE`, автоматический `RESUME`) | `STATUS_CHANGED` |
| `TicketCommentAdded` | PUBLIC — другой стороне (клиент ↔ исполнитель); INTERNAL — исполнителю, если автор не он | `NEW_COMMENT` |
| `TicketEscalated` | руководителям новой группы | `TICKET_ESCALATED` |
| `SlaWarning`, `SlaBreached` | исполнителю (если нет — руководителям группы); при `SlaBreached` ещё руководителям группы. Сами события появятся на этапе 4, обработку сделать сейчас | `SLA_WARNING`, `SLA_BREACHED` |

- Руководители группы — пользователи с ролью SUPERVISOR из `group_members` этой группы; если таких нет — все активные SUPERVISOR.
- Заголовок и текст — по-русски, с номером обращения (например, «TF-000123: назначено вам») и без ПДн клиента.

**E3. API (SPEC §11).**
- `GET /notifications` — пагинация, параметр `unreadOnly`;
- `GET /notifications/unread-count`;
- `POST /notifications/{id}/read`;
- `POST /notifications/read-all`.

Доступны только свои уведомления, чужое → 404.

## F. Тесты

**F1. Unit.**
- `PiiMaskerTest`, `PromptBuilderTest`, `MockLlmClientTest`.
- `LlmResponseParserTest`: JSON в тексте и в ```` ```json ````, лишние поля, неизвестная категория, `confidence` вне 0..1, пустой ответ.
- `RuleBasedClassifierTest`: веса, равенство → меньший id, `ё → е`, GENERAL, подсказка клиента, маркеры приоритета.
- `RoutingServiceTest`:
  - ИИ выше порога;
  - ниже порога → правила и подсказка `PENDING`;
  - `FAILED` → правила;
  - неактивная категория от ИИ → правила;
  - выбор наименее загруженного;
  - равенство → кто давнее получал обращение → меньший id;
  - перегрузка → остаётся `NEW`, ровно одно уведомление;
  - заблокированный агент и не-AGENT исключены;
  - эскалированное обращение не меняет группу.
- `NotificationRecipientResolverTest`, `OutboxPublisherTest`.

**F2. Интеграционные тесты ticket-service.** Testcontainers PostgreSQL и Kafka: Kafka добавить в `IntegrationTestBase` singleton-контейнером.

`TicketRoutingIT`:
- создание → запись outbox → сообщение в `ticket.ai-analysis.requested` (конверт и payload проверить тестовым consumer);
- тестовый продюсер шлёт `AiAnalysisCompleted` → обращение `ASSIGNED`, подсказка `APPLIED`, история `AI_APPLIED` и `ASSIGNED`, уведомления исполнителю и клиенту;
- повторное то же сообщение ничего не меняет;
- результат ниже порога → маршрутизация по правилам;
- `ai.enabled=false` → назначение по правилам без Kafka-запроса;
- нет ответа ИИ → назначает fallback-джоба (короткий таймаут в настройке);
- эскалация → назначение в новой группе.

`DeadLetterIT`: «ядовитое» сообщение в `ticket.ai-analysis.completed` попадает в `.DLT`, счётчик растёт.

`NotificationApiIT`: RBAC и отметки прочтения.

Ожидания — через Awaitility, без `Thread.sleep`.

**F3. Интеграционные тесты ai-assistant-service.** Testcontainers Kafka; WireMock вместо OpenRouter; `AI_PROVIDER=openrouter`.
- Валидный ответ → `SUCCESS` со всеми полями.
- E-mail и телефон из описания не попали в тело запроса к LLM (`verify` в WireMock).
- 500, затем 200 → успех после повтора.
- Дважды мусор → `FAILED`.
- Поле `usage` → токены.

**F4. Существующие тесты.** Lifecycle, assign и query полагались на `NEW` без исполнителя — поправить честно. Где проверяется взятие (`TAKE`), отключать маршрутизацию настройками теста (`ai.enabled=false` и выключенные fallback и after-commit-маршрутизация), а не удалять проверку.

## G. Smoke и e2e под автоматическую маршрутизацию

**G1. `scripts/smoke.sh`.**
- После создания обращения опрашивать его до 30 с, пока не появится статус `ASSIGNED`.
- Определить исполнителя и войти под его демо-учёткой: соответствие id → e-mail взять из `GET /api/v1/admin/users` под администратором.
- Дальше — прежний сценарий.
- Добавить строки `PASS routed` и `PASS notification for assignee`.

**G2. Playwright, `frontend/e2e/lifecycle.spec.ts`.**
- Клиент создаёт обращение; в течение 20 с карточка показывает категорию и исполнителя.
- Дальше работает назначенный агент: логин по ФИО исполнителя из таблицы демо-учёток в `e2e/support.ts`.
- Шаг «взять из Неназначенных» убрать из e2e: взятие покрыто интеграционными тестами. Записать это в DEV_NOTES.
- Остальные шаги и скриншоты 2b сохранить.

## H. Критерии приёмки
1. `cd backend && ./mvnw -B verify` зелёный во всех модулях; число тестов выросло. Если трогал frontend — `npm run lint && npm run typecheck && npm test && npm run build` зелёные.
2. `docker compose up --build -d` → все контейнеры healthy. Ручная проверка:
   - клиент создаёт обращение в UI;
   - в Kafka UI (`http://localhost:8090`) видны сообщения в `ticket.ai-analysis.requested`, `ticket.ai-analysis.completed`, `ticket.events`;
   - через 1–3 с у обращения есть категория, группа и исполнитель;
   - в БД есть записи `ai_suggestions` и `notifications`, исполнитель видит их через `GET /notifications`.

   Выводы curl и SQL — в DEV_NOTES.
3. **Отказ ИИ-сервиса:** `docker compose stop ai-assistant-service` → создать обращение → через `ai.analysis_timeout_seconds` (+30 с) оно назначено по правилам (`tickets_routed_total{method="RULES"}`). Затем поднять сервис обратно.
4. **Отказ Kafka:** остановить Kafka на 30 с → создать обращение → ответ 201, запись outbox `NEW`. После запуска Kafka событие опубликовано и обращение маршрутизировано (NFR-03). Записать наблюдение.
5. **Реальная модель:** если в `.env` задан `LLM_API_KEY` и `AI_PROVIDER=openrouter` — прогон на 3 разных обращениях; в DEV_NOTES записать модель, задержку и ответы. Если ключа нет — пропустить и так и написать. Ключ не коммитить и не выводить в лог.
6. `./scripts/smoke.sh` → `SMOKE OK`; `cd frontend && npm run e2e` зелёный.
7. SPEC → версия 1.3: колонка `outbox_events.next_attempt_at`, уточнения алгоритма 1 (подсказка клиента, повторная маршрутизация при смене классификации), состав полей событий, таблица получателей уведомлений. `docs/api/openapi.json` обновлён скриптом `scripts/export-openapi.sh`.
8. `docs/DEV_NOTES.md` → «Этап 3» (версии, отклонения, выводы команд). README: как переключить `AI_PROVIDER`, где Kafka UI. `docs/ROADMAP.md` — строка этапа. Тег `phase-3`.
