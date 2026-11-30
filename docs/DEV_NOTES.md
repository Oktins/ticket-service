## Этап 1 — Каркас, инфраструктура и ядро backend (30.10.2026)

### Сделано
- Многомодульный Maven-проект: `contracts` (пустой пакет), `ticket-service`, каркас `ai-assistant-service`.
- Docker Compose: PostgreSQL 17, Kafka 4.1 KRaft (внутренний listener `kafka:9092`, внешний `localhost:9094`), Kafka UI, оба сервиса. Healthcheck и `depends_on: service_healthy`.
- Flyway: 18 таблиц, ограничения, индексы (включая `lower(email)`, частичный индекс по `resolution_due_at`, GIN по `search_vector`), комментарии на русском, справочники.
- Аутентификация: регистрация клиента, JWT HS256 (jjwt), refresh в HttpOnly-cookie с ротацией и отзывом семейства, BCrypt 10, блокировка, 5 неудач за 15 минут.
- Администрирование пользователей, групп, категорий и ключевых слов, SLA-политик, настроек и производственного календаря.
- Календарь isdayoff.ru (адаптер `IsDayOffClient`, 2 повтора на сеть и HTTP 5xx), DEFAULT при недоступности, ручные дни `MANUAL` не перезаписываются.
- `SlaCalculator` и жизненный цикл обращения: автомат статусов, взятие, назначение, эскалация, комментарии, авто-возобновление, оценка.
- Демо-данные профиля `demo`: пользователи, членство в группах, 12 опубликованных и 2 черновые статьи, 10 обращений.
- Тесты: unit алгоритмов и токенов, интеграционные на Testcontainers PostgreSQL 17 и WireMock. `./mvnw -B verify` зелёный, отчёт JaCoCo в `backend/ticket-service/target/site/jacoco`.

### Версии
- Java 21, Spring Boot 4.0.9, Spring Framework 7.0.10, Hibernate ORM 7.2.25.Final
- Jackson 3.1.7, PostgreSQL JDBC 42.7.14, Flyway 11.14.1, Caffeine 3.2.4
- jjwt 0.12.6, MapStruct 1.6.3, springdoc-openapi 3.0.3, Lombok 1.18.48
- Testcontainers 2.0.5, WireMock 3.13.2, JaCoCo 0.8.16
- PostgreSQL 17-alpine, Apache Kafka 4.1.2, Kafka UI (kafbat) v1.4.2, Eclipse Temurin 21

### Отклонения от SPEC
- Запись в `outbox_events` и код Kafka не делаются: этап 1 явно исключает Kafka-приложение. Таблицы созданы.
- Frontend, nginx, Prometheus и Grafana в compose не входят — это следующие этапы. `GET /actuator/prometheus` открыт на порту сервиса, чтобы локальный стенд можно было снимать без отдельной сети.
- `refresh_tokens.token_hash` — `VARCHAR(64)`, не `CHAR(64)`. Hibernate 7 при `ddl-auto=validate` сопоставляет `String` с varchar, а PostgreSQL `CHAR` отдаёт как `bpchar`.
- Порт PostgreSQL на хосте задаётся `POSTGRES_PORT` (по умолчанию 5432). Внутри сети compose сервис по-прежнему слушает 5432. На машине с уже установленным PostgreSQL порт хоста можно сменить, не трогая приложение.
- Недоступность isdayoff отвечает HTTP 503 с кодом `EXTERNAL_SERVICE_UNAVAILABLE`. В SPEC для 503 указан только `AI_UNAVAILABLE`.
- `ASSIGN` и `ESCALATE` выполняются отдельными запросами (`/assign`, `/escalate`): в теле `/transitions` нет исполнителя и группы. Эти действия на `/transitions` возвращают 422.
- Пересчёт SLA при смене приоритета идёт от `created_at`. Длительности уже завершённых пауз отдельно не хранятся (есть только текущая `sla_paused_at`), поэтому прошлые паузы в новый срок не переигрываются.
- Поле `aiSuggestionId` у комментария отклоняется до этапа 3: подсказок ИИ ещё нет.
- Исторические 60–80 обращений из §6.4 не создаются. По заданию этапа 1 посеяно 10 обращений; большой набор — позже.
- Проверка isdayoff за 2026 (`cc=by&pre=1`): HTTP 200, `text/plain`, 365 символов, алфавит `0`,`1`,`2`. Код `101` для года без данных приходит как HTTP 404 и тело `101`. Фикстура: `backend/ticket-service/src/test/resources/wiremock/isdayoff-2026-by.txt`.

### Как проверить
```bash
cp .env.example .env
docker compose up --build -d
curl -s http://localhost:8081/actuator/health
```
- Swagger: http://localhost:8081/swagger-ui.html
- Kafka UI: http://localhost:8090
- ИИ-каркас: http://localhost:8082/actuator/health
- Демо-пароль `Demo1234!`: `admin@ticketflow.by`, `supervisor@ticketflow.by`, `agent1@ticketflow.by` … `agent5@ticketflow.by`, `client1@ticketflow.by` … `client4@ticketflow.by`
- Календарь: `POST /api/v1/admin/calendar/sync?year=2026` под администратором
- Тесты: `cd backend && ./mvnw -B verify`

### Известные ограничения
- Маршрутизация, Kafka, уведомления, отчёты и UI — следующие этапы.
- При недоступном isdayoff сроки считаются по правилу «суббота и воскресенье выходные», пока администратор не синхронизирует год.
- Access-токен после logout живёт до истечения 15 минут; отзывается refresh-токен.

## Этап 1b — Исправления по ревью этапа 1 (30.10.2026)

### Сделано
- A1. `V3__sla_paused_minutes.sql`: накопленные рабочие минуты паузы. Сроки первого ответа, предупреждения и решения считаются от `created_at` по одной формуле `длительность + P`. `applyPause` прибавляет `businessMinutesBetween` и обнуляет `sla_paused_at`. Вызов и при ручном `RESUME`, и при ответе клиента.
- A2. `ASSIGN` из `NEW`, `ASSIGNED`, `IN_PROGRESS`, `WAITING_CUSTOMER`. Из `NEW` статус становится `ASSIGNED`, в остальных не меняется. История `STATUS_CHANGED` пишется только при реальной смене статуса.
- A3. Ротация refresh: условный `UPDATE` `revoked_at IS NULL`. Ноль строк — повторное использование, семейство отзывается в `REQUIRES_NEW`, ответ 401.
- A4. `POST /api/v1/auth/logout` без access-токена: отзыв по cookie, ответ 204 и очистка cookie даже без токена.
- A5. `application-test.yml` перенесён в `src/test/resources`.
- A6. `scripts/smoke.sh` и раздел в `README.md`.
- B1. Ограничитель входа на Caffeine: окно 15 минут, не больше 10 000 ключей, время от внедрённого `Clock`.
- B2. Для неизвестного e-mail выполняется BCrypt по фиктивному хешу, созданному при старте. Сообщение об ошибке прежнее.
- B3. Ночная пересинхронизация лет, где остались дни `DEFAULT` (`ticketflow.calendar.resync-enabled`, в тестах выключено). `MANUAL` не перезаписывается.
- B4. Кэш активных SLA-политик вынесен в `SlaPolicyProvider`, чтобы `@Cacheable` не обходился самовызовом.
- B5. Сортировка `priority` идёт по рангу `@Formula` (CRITICAL выше HIGH, MEDIUM и LOW).
- B6. Отдельные тесты жизненного цикла, переназначения, пользователей и справочников.
- B7. Поиск пользователей экранирует `%`, `_` и `\` так же, как поиск обращений.

### Версии
- Без изменений относительно этапа 1.

### Отклонения от SPEC
- нет

### Как проверить
```bash
cd backend && ./mvnw -B verify
docker compose up --build -d
./scripts/smoke.sh
```
Повторный `up --build -d` без `down -v` накатил V3 на существующую БД: схема была v2, стала v3 (`sla paused minutes`).

`./mvnw -B verify`: 73 теста (72 в ticket-service, 1 в ai-assistant-service), падений нет.

JaCoCo (`backend/ticket-service/target/site/jacoco`), инструкции / строки:
- пакеты `domain`: 93,8% / 94,0%
- пакеты `application`: 65,5% / 68,1%

`grep -r "test-jwt-secret" backend/ticket-service/src/main` — пусто.

Вывод `./scripts/smoke.sh`:
```
TicketFlow smoke http://localhost:8081
PASS health
PASS login client1
PASS create ticket 19
PASS login agent1
PASS take
PASS start
PASS wait customer
PASS client reply
PASS auto resume
PASS resolve
PASS close
PASS foreign ticket 404
PASS illegal transition 409
PASS bad password 401
SMOKE OK
```

### Известные ограничения
- Смена роли агента на другую или его блокировка не снимает членство в группах и не снимает уже назначенные обращения. Маршрутизация этапа 3 обязана выбирать только активных агентов.
- Access-токен после выхода остаётся действительным до истечения 15 минут; отзывается refresh-токен.
- Если isdayoff недоступен, дни `DEFAULT` остаются до ближайшей ночной пересинхронизации или ручного `POST /admin/calendar/sync`.

## Этап 2 — Frontend (ядро) (30.10.2026)

### Сделано
- A. `GET /api/v1/support-groups/{id}/members` для SUPERVISOR и ADMIN: только активные агенты группы. SPEC 1.2, OpenAPI обновлён, `GroupMembersIT`.
- B. Каркас SPA: типы из OpenAPI (`npm run api:types`), клиент на `fetch`, access-токен только в памяти, один refresh на пачку 401 и между вкладками через Web Locks, Problem Details, layout и меню по ролям.
- C. Экраны входа, регистрации, «Мои обращения», «Новое обращение», очередь (вкладки агента и «Все» у руководителя), админ-разделы пользователей, групп, категорий, SLA, календаря и настроек. Фильтры списков живут в query-параметрах URL.
- D. `availableActions` по матрице SPEC §5. Карточка: шаги статуса, реквизиты, переписка с пометкой внутренних комментариев, история, действия с `version`. Правая колонка под будущую ИИ-панель пустая.
- E. `frontend/Dockerfile` и nginx: SPA и `/api` на порту 8080. Cookie `refresh_token` через nginx: HttpOnly, SameSite=Strict, без Secure.
- F. Vitest: матрица действий, один refresh при параллельных 401, формы, RoleGuard, метки, фильтр очереди.
- G. Kafka, ИИ, уведомления, база знаний, дашборд и отчёты не добавлялись.

### Версии
- Backend без изменений относительно этапа 1b.
- Node 24, React 19.3.1, React DOM 19.3.1, React Router 8.5.1, Ant Design 6.6.8, `@ant-design/icons` 6.3.4, Vite 8.3.5, TypeScript 5.9.3, TanStack Query 5.105.0, Zustand 5.0.16, React Hook Form 7.91.0, Zod 4.6.7, dayjs 1.11.23, Vitest 5.0.5, MSW 3.0.3, Testing Library React 16.3.3.
- TypeScript 5.9.3 — последняя ветка 5.x, которую принимают `openapi-typescript` и `typescript-eslint`. TypeScript 7 этими пакетами не резолвится.

### Отклонения от SPEC
- нет

### Как проверить
```bash
cd backend && ./mvnw -B verify
cd frontend && npm ci && npm run lint && npm run typecheck && npm test && npm run build
docker compose up --build -d
./scripts/smoke.sh
```
Интерфейс: http://localhost:8080. Локальная разработка: `cd frontend && npm run dev` (прокси `/api` → `localhost:8081`).

`./mvnw -B verify`: 74 теста (73 в ticket-service, включая `GroupMembersIT`, 1 в ai-assistant-service), падений нет.

`npm test` во frontend: 40 тестов, 6 файлов, падений нет. `npm run lint` без предупреждений, `npm run build` успешен.

Вывод `./scripts/smoke.sh`:
```
TicketFlow smoke http://localhost:8081
PASS health
PASS login client1
PASS create ticket 20
PASS login agent1
PASS take
PASS start
PASS wait customer
PASS client reply
PASS auto resume
PASS resolve
PASS close
PASS foreign ticket 404
PASS illegal transition 409
PASS bad password 401
SMOKE OK
```

В браузере на `http://localhost:8080`: форма входа, вход `client1@ticketflow.by`, список «Мои обращения» с датами `DD.MM.YYYY HH:mm` и меню клиента. Через nginx `POST /api/v1/auth/login` ставит `Set-Cookie: refresh_token; HttpOnly; SameSite=Strict` без флага Secure.

### Экраны
| Экран | Маршрут | Требования |
|---|---|---|
| Вход | `/login` | вход, 401 и 429 |
| Регистрация клиента | `/register` | FR-01 |
| Мои обращения | `/tickets` | FR-08 |
| Новое обращение | `/tickets/new` | FR-06 |
| Карточка | `/tickets/:id` | FR-09–FR-12, FR-15, FR-17, FR-20, FR-23, UC-16 |
| Очередь | `/queue` | FR-13, FR-14 |
| Пользователи | `/admin/users` | FR-25 |
| Группы | `/admin/groups` | FR-26 |
| Категории | `/admin/categories` | FR-26 |
| SLA-политики | `/admin/sla` | FR-26 |
| Календарь | `/admin/calendar` | FR-27 |
| Настройки | `/admin/settings` | FR-28 |

### Известные ограничения
- Фильтр «исполнитель» в очереди руководителя — числовой id: отдельного справочника пользователей для SUPERVISOR нет.
- В меню нет пунктов ИИ, уведомлений, базы знаний, дашборда и отчётов: это этапы 3–4, для них оставлены `features/` и пустая колонка карточки.
- Access-токен после выхода живёт до 15 минут; отзывается refresh-cookie.

## Этап 2b — Доработки frontend по ревью и сквозной e2e-тест (15.11.2026)

### Сделано
- A (Cursor, `f724fa9`). Форма комментария во вкладке «Переписка», подпись `RESUME` «Возобновить», серверная сортировка таблиц с параметром `sort`, «—» вместо относительного срока у финальных статусов, список агентов группы в фильтре руководителя, завершение сессии при повторном 401, Prettier в `npm run lint`, ленивые админ-разделы.
- B (Claude Code). Playwright 1.64.1: `frontend/playwright.config.ts` (Chromium, `ru-RU`, `Europe/Minsk`, 1440×900, один воркер, без повторов), `e2e/lifecycle.spec.ts` (8 шагов, 17 скриншотов), `e2e/access.spec.ts` (403, чужое обращение, refresh в двух вкладках), `e2e/support.ts`.
- Отдельный `tsconfig.e2e.json` (типы `node`) для `e2e/` и `playwright.config.ts`; `npm run typecheck` проверяет оба проекта. Основной `tsconfig.json` без типов Node.
- Тестовый крючок `window.__ticketflowExpireAccess` из `src/api/session.ts` удалён. Просроченный access-токен моделируется в тесте: `page.route` один раз отвечает 401 на `/api/v1/tickets` в каждой из двух вкладок, затем обе одновременно перезапрашивают список. Проверяется, что обе вкладки остались на `/tickets`, оба `/auth/refresh` ответили 200 и шли строго по очереди (журнал `start, end, start, end`).
- Заголовок страницы 403 — «Нет доступа», тест `guards.test.tsx` обновлён.

### Дефекты приложения, найденные e2e
1. **Production-сборка отдавала пустую страницу.** После блока A vendor-чанк дробился по `maxSize: 450_000`; rolldown разрывал циклические зависимости antd, и модуль читался до инициализации (`TypeError: Cannot destructure property 'ESC'`). Vitest и `vite dev` этого не видят. Теперь чанки группируются по пакетам (`react`, `rc`, `ant-design`, `vendor`) с `includeDependenciesRecursively: false`, сам antd делится автоматически по ленивым маршрутам. Самый большой чанк 387 кБ, предупреждения о размере нет, `chunkSizeWarningLimit` не менялся.
2. **Формы «Новое обращение» и «Создать сотрудника» отправляли пустые поля.** Поля antd были подключены через `register` из react-hook-form: `ref` у antd `Input` не DOM-элемент, значение не читалось, валидация всегда падала («Тема от 5 до 200 символов»). Поля переведены на `Controller`, как в формах входа и регистрации.
3. **Окно «Оценить» отправляло `rating: 0`.** Повторный клик по выбранной звезде сбрасывал оценку (поведение `Rate` по умолчанию), backend отвечал 400. Теперь `allowClear={false}`, кнопка неактивна без оценки.
4. **Незавершённый запрос после 401.** Клиент не читал тело ответа 401 (в том числе `/auth/refresh` на странице входа), запрос в браузере оставался незавершённым и держал соединение. Тело теперь отменяется (`discardBody` в `client.ts`).

В самих тестах правились только локаторы и ожидания (однозначность по строке таблицы, ожидание появления `q` в адресе после задержки ввода, ожидание конца анимации модального окна перед снимком).

### Версии
- Backend без изменений.
- Добавлено во frontend: `@playwright/test` 1.64.1 (Chromium Headless Shell 156.0.8078.4), `@types/node` 26.6.6. Остальное как в этапе 2.

### Отклонения от SPEC
- нет

### Как проверить
```bash
cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./mvnw -B verify
cd frontend && npm ci && npm run lint && npm run typecheck && npm test && npm run build
docker compose up --build -d && docker compose ps
./scripts/smoke.sh
cd frontend && npx playwright install chromium && npm run e2e
```
Прогон 15.11.2026:
- `./mvnw -B verify`: `Tests run: 73` (ticket-service) и `Tests run: 1` (ai-assistant-service), `BUILD SUCCESS`.
- frontend: `eslint` и `prettier --check` чистые, `tsc` по двум проектам без ошибок, `Test Files 7 passed (7)`, `Tests 43 passed (43)`, сборка без предупреждений.
- `docker compose ps`: все 6 контейнеров `healthy`. `./scripts/smoke.sh`: 14 `PASS`, `SMOKE OK`.
- `npm run e2e`:
```
  ✓  1 [chromium] › e2e/access.spec.ts:5:1 › клиент не входит в администрирование и чужое обращение (3.5s)
  ✓  2 [chromium] › e2e/access.spec.ts:19:1 › просроченный access-токен в двух вкладках не завершает сессию (5.0s)
  ✓  3 [chromium] › e2e/lifecycle.spec.ts:17:1 › жизненный цикл обращения через nginx (29.2s)
  3 passed (39.2s)
```

### Скриншоты (`docs/screenshots/`)
`01-login`, `02-register`, `03-client-tickets`, `04-new-ticket`, `05-client-ticket-card`, `06-agent-queue`, `07-agent-ticket-card`, `08-action-modal-wait`, `09-escalate-modal`, `10-supervisor-all`, `11-reassign-modal`, `12-admin-users`, `13-admin-groups`, `14-admin-categories`, `15-admin-sla`, `16-admin-calendar`, `17-admin-settings`. Перезаписываются при каждом прогоне e2e.

### Известные ограничения
- Каждый прогон e2e оставляет в БД два-три обращения `E2E <timestamp>` и одного сотрудника `e2e-<timestamp>@ticketflow.test`; на скриншотах `03` и `12` они видны. Для чистых снимков в ПЗ: `docker compose down -v`, `up --build -d`, один прогон e2e (том БД при этом пересоздаётся).
- Снимок `12-admin-users` делается с фильтром `ticketflow`, чтобы в кадр не попадали учётки, зарегистрированные вручную.
- На машине по умолчанию JDK 24; backend проверялся на JDK 21 из Homebrew через `JAVA_HOME`.
- Access-токен после выхода живёт до 15 минут; отзывается refresh-cookie.

## Этап 3 — Kafka, transactional outbox, ИИ-классификация и маршрутизация (15.11.2026)

### Сделано
- A. Модуль `contracts`: `EventEnvelope`, `Topics`, `EventTypes`, record-классы событий, `EventJson` (Jackson 3, без Spring). Kafka в обоих сервисах: 3 топика и их `.DLT` (3 партиции, RF 1), продюсер `acks=all` и `enable.idempotence=true`, observation для `KafkaTemplate` и listener-контейнеров. `DefaultErrorHandler` с `ExponentialBackOff` (3 повтора, 1 → 2 → 4 с) и `DeadLetterPublishingRecoverer`, счётчик `kafka_dlt_messages_total{topic}`. `KafkaHealthIndicator`, группа readiness (db, kafka), healthcheck compose переведён на `/actuator/health/readiness`.
- B. `V4__outbox_next_attempt.sql`, `OutboxEventRecorder` (`Propagation.MANDATORY`), `TicketEventPublisher` — события пишутся при создании, `TAKE`, `ASSIGN`, каждом переходе, комментарии, эскалации и маршрутизации. `OutboxPublisher`: пачка до 50, `FOR UPDATE SKIP LOCKED`, задержка `min(2^attempts, 300)` с, `FAILED` после 10 попыток, gauge `outbox_pending`. Прямых вызовов `KafkaTemplate` в бизнес-коде нет: единственный отправитель — `KafkaOutboxSender`.
- C. ai-assistant-service: `PiiMasker`, `PromptBuilder`, порт `LlmClient` с `OpenAiCompatibleLlmClient` (2 повтора на 429, 5xx и таймаут) и `MockLlmClient`, `LlmResponseParser`, `ClassificationService`, `AiAnalysisListener`. Метрики `ai_requests_total{type,status,provider}`, `ai_latency_seconds{type}`, `ai_tokens_total{kind}`.
- D. `AiSuggestion`, идемпотентный потребитель `ticket.ai-analysis.completed`, `RuleBasedClassifier`, `AgentSelector`, запрос нагрузки Q2 (`AgentLoadRepository`), `RoutingService` (алгоритм 1), маршрутизация после коммита при `ai.enabled=false`, `RoutingFallbackJob`, повторное назначение после эскалации и смены классификации (`RoutingService.reclassify` — общий метод для этапа 3b), метрика `tickets_routed_total{method}`.
- E. `Notification`, `NotificationRecipientResolver`, потребитель `ticket.events`, вставка `ON CONFLICT DO NOTHING`, API `/notifications`.
- F. Тесты: backend 208 (было 74). Unit: `PiiMaskerTest`, `PromptBuilderTest`, `MockLlmClientTest`, `LlmResponseParserTest`, `RuleBasedClassifierTest`, `AgentSelectorTest`, `RoutingServiceTest`, `NotificationRecipientResolverTest`, `OutboxPublisherTest`, `KafkaHealthIndicatorTest`, `EventJsonTest`. Интеграционные: `TicketRoutingIT` (10), `RulesRoutingIT`, `DeadLetterIT`, `NotificationApiIT`, `ClassificationIT` (Kafka + WireMock вместо OpenRouter).
- G. `scripts/smoke.sh` ждёт `ASSIGNED` и входит под назначенным агентом (`PASS routed`, `PASS notification for assignee`). В e2e шаг «взять из Неназначенных» убран: взятие покрыто `TicketLifecycleIT` и `TicketRoutingIT.aiResult_afterTake_keepsAssignee`. Дальше работает агент, которого назначила система (ФИО → e-mail в `e2e/support.ts`).

### Дефекты, найденные на стенде
1. nginx во frontend кэшировал IP ticket-service при старте: после пересоздания контейнера backend все запросы `/api` получали 502. Добавлены `resolver 127.0.0.11` и `proxy_pass` через переменную.
2. `KafkaHealthIndicator` отвечал 500 вместо 503, когда имя брокера не резолвилось: `AdminClient.create` бросал исключение вне `try`. Исправлено, добавлен тест.
3. Штатный `LoggingProducerListener` писал в лог начало тела сообщения при ошибке отправки, а в `AiAnalysisRequested` есть тема и описание. Содержимое из логов убрано в обоих сервисах.

### Версии
- Spring Kafka 4.0.8, kafka-clients 4.1.2, Testcontainers Kafka 2.0.5 (образ `apache/kafka:4.1.2`). Остальное без изменений: Spring Boot 4.0.9, Java 21, PostgreSQL 17, Jackson 3.1.7, WireMock 3.13.2.
- Frontend без новых зависимостей; `src/api/schema.d.ts` перегенерирован из `docs/api/openapi.json`.

### Отклонения от SPEC
- **`TicketCreated` уведомляет клиента, хотя он автор действия.** Задание одновременно требует «автора никогда не уведомляем» и «`TicketCreated` → клиенту»; буквально первое правило делает второе пустым. Сделано как подтверждение регистрации обращения, записано в SPEC §7.6.
- **Уведомление о перегрузке группы имеет тип `TICKET_ESCALATED`.** Отдельного типа в `CHECK` таблицы `notifications` нет, миграцию задание не предусматривает. Заголовок: «TF-…: нет свободных агентов».
- **`TicketStatusChanged.action = CLASSIFY`.** При смене категории назначенное обращение возвращается в `NEW` и сразу назначается в новой группе. Такого перехода нет в таблице §5, поэтому действие названо по причине. Записано в SPEC §7.4 и §8.
- **Сериализация Kafka — строки, JSON собирает `EventJson`.** На уровне клиента стоят `StringSerializer` и `ErrorHandlingDeserializer` поверх `StringDeserializer`; конверт разбирается в слушателе, ошибка разбора (`EventFormatException`) не повторяется и уходит в DLT. Так outbox отправляет ровно тот JSON, что сохранён в таблице.
- **Назначение системой проверяет `TicketStateMachine.assignBySystem`** (только из `NEW`): в автомате `ASSIGN` требовал роль SUPERVISOR.
- **Эскалация из `ASSIGNED` и `IN_PROGRESS` теперь пишет в историю ещё и `STATUS_CHANGED`** (раньше только `ESCALATED`): каждое событие `TicketStatusChanged` имеет пару в истории.
- **Индикатор `aiAssistant` не добавлен**: синхронных вызовов ИИ-сервиса на этом этапе нет, он появится на этапе 3b. `AI_SERVICE_URL` и `INTERNAL_API_KEY` в compose уже переданы.
- **Публикатор outbox прекращает проход после первой ошибки отправки**: при недоступном брокере иначе каждая запись пачки ждала бы таймаут 5 с. Остальные записи остаются `NEW` без увеличения `attempts`.
- **Метрики `tickets_created_total` и `ticket_transitions_total{action}`** из SPEC §13 не добавлялись: в задании этапа их нет.
- **Исторические обращения (SPEC §6.4, «появляются на этапе 3»)** не создавались: в `phase-3.md` их нет, по дорожной карте они относятся к этапу 4.

### Как проверить
```bash
cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./mvnw -B verify
cd frontend && npm ci && npm run lint && npm run typecheck && npm test && npm run build
docker compose up --build -d && docker compose ps
./scripts/smoke.sh
cd frontend && npm run e2e
```
Прогон 15.11.2026:
```
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0      contracts
[INFO] Tests run: 147, Failures: 0, Errors: 0, Skipped: 0    ticket-service
[INFO] Tests run: 58, Failures: 0, Errors: 0, Skipped: 0     ai-assistant-service
[INFO] BUILD SUCCESS
```
Frontend: lint и Prettier чистые, `Tests 43 passed (43)`, сборка без предупреждений. `docker compose ps`: 6 контейнеров `healthy`.
```
TicketFlow smoke http://localhost:8081
PASS health
PASS login client1
PASS create ticket 63
PASS routed to user 14 (Доступ и учётные записи, Первая линия)
PASS login agent1@ticketflow.by
PASS notification for assignee
PASS start
PASS wait customer
PASS client reply
PASS auto resume
PASS resolve
PASS close
PASS foreign ticket 404
PASS illegal transition 409
PASS bad password 401
SMOKE OK

  ✓  1 e2e/access.spec.ts › клиент не входит в администрирование и чужое обращение (5.5s)
  ✓  2 e2e/access.spec.ts › просроченный access-токен в двух вкладках не завершает сессию (2.1s)
  ✓  3 e2e/lifecycle.spec.ts › жизненный цикл обращения через nginx (27.9s)
  3 passed (36.8s)
```

### Ручная проверка на стенде (`AI_PROVIDER=mock`)
**Основной сценарий.** `POST /tickets` «Не печатает принтер» → 201, `NEW`. Через 4 с:
```
{"number":"TF-000060","status":"ASSIGNED","priority":"MEDIUM","categoryName":"Оборудование","groupName":"Инфраструктура и сеть","assigneeName":"Марина Ковалёва"}
ai_suggestions:  CLASSIFICATION | APPLIED | HARDWARE | MEDIUM | POSITIVE | 0.920 | mock | mock-keywords-v1 | 415
ticket_history:  CREATED → AI_APPLIED (Уверенность 0.920) → CATEGORY_CHANGED (Метод: ИИ) → STATUS_CHANGED NEW→ASSIGNED → ASSIGNED (ИИ)
outbox_events:   TicketCreated, AiAnalysisRequested, TicketStatusChanged, TicketAssigned — все PUBLISHED, attempts 0
notifications:   client2 TICKET_CREATED, client2 STATUS_CHANGED, agent2 TICKET_ASSIGNED «TF-000060: назначено вам», client2 TICKET_ASSIGNED
GET /notifications под agent2: {"ticketId":60,"type":"TICKET_ASSIGNED","title":"TF-000060: назначено вам","read":false}
```
Сообщения в топиках (`kafka-get-offsets.sh`): `ticket.ai-analysis.requested` 9, `ticket.ai-analysis.completed` 9, `ticket.events` 87, `.DLT` 0. Kafka UI: http://localhost:8090.

**Отказ ИИ-сервиса.** `docker compose stop ai-assistant-service` → `POST /tickets` «Счёт за ноябрь» → 201; readiness ticket-service остаётся `UP`. Через 87 с обращение назначено: «Биллинг и оплата», группа «Биллинг», история `CATEGORY_CHANGED (Метод: правила)` и `ASSIGNED (правила)`, записей `ai_suggestions` нет, `tickets_routed_total{method="RULES"} 1.0`. После `docker compose start` запоздавший результат сохранён как `PENDING`, исполнитель не изменился.

**Отказ Kafka.** `docker compose stop kafka` на 31 с → `POST /tickets` «Не работает VPN» → 201 за 0,09 с. Через 20 с в outbox: `TicketCreated NEW attempts 2`, `AiAnalysisRequested NEW attempts 0`, `outbox_pending 2.0`; readiness `DOWN` (503), liveness `UP`, чтение обращений работает. После запуска брокера все события `PUBLISHED`, обращение маршрутизировано через 36 с после создания (метод ИИ, «Сеть и интернет», приоритет HIGH). События не потеряны (NFR-03).

**Реальная модель.** Пропущено: в `.env` нет `LLM_API_KEY`, стенд работает с `AI_PROVIDER=mock`. Путь OpenRouter проверен только `ClassificationIT` на WireMock.

### Известные ограничения
- При `ai.enabled=false` ответ `POST /tickets` содержит статус `NEW`: маршрутизация выполняется после коммита, результат виден следующим запросом.
- Резервная джоба берёт 100 самых старых неназначенных обращений за проход. Если столько обращений застряло из-за перегрузки, более новые дождутся следующих проходов.
- Карточка обращения в интерфейсе сама не обновляется: назначенного исполнителя клиент видит после перезагрузки страницы. ИИ-панель и колокольчик — этап 3b.
- В интеграционных тестах фоновые задачи маршрутизации выключены настройками профиля `test` (`after-commit-enabled`, `fallback.enabled`), чтобы проверки взятия (`TAKE`) не зависели от них; `RulesRoutingIT` и `TicketRoutingIT` включают или вызывают их явно.
- На стенде закрыты 20 тестовых обращений `E2E …`, оставшихся от отладки этапа 2b: резервная маршрутизация раздала их агентам первой линии, и нагрузка подошла к лимиту 15. Сами записи остались в БД.


## Этап 3b — ИИ в интерфейсе и самообслуживание (30.11.2026)

### Сделано

- ИИ-сервис принимает синхронные запросы на черновик и самообслуживание. Внутренние маршруты защищены ключом. Перед вызовом провайдера данные маскируются, метрики помечаются типом запроса.
- Ticket-service вызывает ИИ вне транзакции БД, повторяет сетевые ошибки и HTTP 5xx, возвращает `503 AI_UNAVAILABLE` при недоступности. Индикатор `aiAssistant` входит в общий health. Readiness проверяет PostgreSQL и Kafka.
- Ассистент ищет опубликованные статьи. Клиент оценивает ответ и может создать обращение с каналом `AI_ASSISTANT`. Агент или руководитель может принять, изменить или отклонить классификацию. Публичная отправка черновика сохраняет связь с подсказкой и источник `AI_DRAFT`.
- В SPA добавлены ИИ-панель, опрос карточки до назначения, редактируемый черновик, ассистент с предзаполнением формы и колокольчик. Уведомление открывает карточку по клику или с клавиатуры и отмечается прочитанным.
- Исправлены синтаксис импорта в `format.test.ts` и настройка MSW 3 `onUnhandledFrame`. Playwright проверяет назначение без перезагрузки и ожидает появления уведомления после асинхронной публикации outbox. OpenAPI выгружен с работающего сервиса, типы фронтенда сгенерированы заново.

### Версии

- Новых зависимостей и миграций нет. Проверка на Java 21, Spring Boot 4.0.9, PostgreSQL 17, Kafka 4.1.2, React 19.3.1, Ant Design 6.6.8, Vitest 5.0.5, MSW 3.0.3, Playwright 1.64.1.

### Отклонения от SPEC

- Для поиска Q6 вопросы очищаются от пунктуации. Слова соединяются через `or` перед вызовом `websearch_to_tsquery`: произвольная формулировка клиента редко целиком совпадает со статьёй. Релевантность определяется `ts_rank`. Выдержка формируется через `ts_headline` без HTML и ограничивается 400 символами.
- В ИИ-панели опрос подсказок продолжается до получения классификации или конца двухминутного окна. Загрузка карточки и подсказок идёт отдельными запросами, поэтому назначение может появиться в интерфейсе раньше подсказки.
- Таймаут чтения между сервисами — 35 секунд на попытку. При временной ошибке возможны ещё две попытки с задержками 1 и 2 секунды. Индикатор ожидания в форме черновика остаётся до ответа или окончательной ошибки.

### Проверки

- `JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./mvnw -B verify` в `backend`: `BUILD SUCCESS`, 270 тестов (contracts — 3, ticket-service — 184, ai-assistant-service — 83).
- `npm run lint && npm run typecheck && npm test && npm run build` в `frontend`: все проверки прошли, Vitest — 71 тест в 12 файлах.
- `AI_PROVIDER=mock docker compose -p ticketflow-3b-check up --build -d --wait`: шесть контейнеров healthy. Проект Compose запущен с отдельным томом PostgreSQL. Первая сборка прервалась на неполной загрузке зависимости из Maven Central, повторная завершилась успешно.
- `./scripts/smoke.sh`: 15 проверок `PASS`, итог `SMOKE OK`.
- `npm run e2e` через nginx после штатной сборки: 3 теста Playwright, `3 passed (43.2s)`. Для повторных прогонов можно задать `E2E_SCREENSHOTS_DIR` и сохранять кадры во временный каталог.
- Проверены четыре скриншота `docs/screenshots/18-ai-panel.png`, `19-reply-draft.png`, `20-assistant.png` и `21-notifications.png`.

### Проверка на демо-данных

- Поиск вернул ожидаемые статьи для вопросов о входе и пароле, VPN, оплате счёта и почте. Существующих демо-статей хватило.
- В браузере под демо-учётками проверено обращение «Не работает VPN из дома». После предзаполнения и отправки открыт канал «ИИ-ассистент», исполнитель появился без перезагрузки. Агент увидел резюме, сгенерировал черновик, изменил текст и отправил его. Клиент открыл карточку из уведомления и увидел ответ. В PostgreSQL подтверждены `AI_ASSISTANT`, `REPLY_DRAFT/MODIFIED` и `AI_DRAFT`.
- Провайдер `mock` использован для сквозной и ручной проверок. Живой вызов OpenRouter пропущен, так как `LLM_API_KEY` в локальном окружении пуст.

## Этап 4 — SLA, автозакрытие, Telegram и база знаний (30.11.2026)

### Сделано

- Планировщик каждую минуту выбирает обращения с наступившим сроком пачками по 100. Проверка, история и outbox выполняются в отдельной транзакции на обращение. На 80 % возникает предупреждение, нарушение срока решения повышает приоритет и уровень эскалации. Пересчёт после паузы возвращает `AT_RISK` в `ON_TRACK`, если новый срок предупреждения ещё впереди.
- Автозакрытие решённого обращения использует производственный календарь, добавляет системный публичный комментарий и событие для уведомления клиента.
- Telegram-адаптер включается токеном, настройкой и ID чата группы. Передаёт номер и реквизиты срока без темы, описания и данных клиента. Ошибка доставки не блокирует уведомления в портале.
- База знаний поддерживает поиск, публикацию, архивирование и разграничение черновиков по ролям. Статьи из ответа ассистента открываются в базе знаний.
- Отдельный загрузчик создаёт 70 исторических обращений и 25 вопросов ассистенту. Синтетические записи не публикуют событий Kafka.

### Проверки

- `AutomationIT`: пороги сроков, история и outbox, повторный запуск без дублей, автозакрытие после выходных, SQL-функция рабочих минут.
- `KnowledgeArticleIT` и Playwright: черновик агента, отказ в публикации агенту, публикация руководителем, доступ клиента и поиск. Сохранение chat_id проверено через админский API.
- `TelegramNotifierTest` (WireMock): состав сообщения, отключение по флагу и токену, один повтор при HTTP 500. Живая отправка требует токен и ID чата.

## Этап 4b — Дашборд и отчёты (30.11.2026)

### Сделано

- Дашборд руководителя с фильтром группы и автообновлением, счётчиками SLA, очередями риска и просрочки, графиками по приоритетам и нагрузке агентов.
- R1–R4 используют SQL-агрегации и рабочие минуты PostgreSQL. Период в Europe/Minsk включает обе выбранные даты. Таблицы и CSV формируются из одного описания колонок.
- Контрольный набор `ReportQueriesIT`: 2 решённых обращения, 50 % в срок, среднее решение 3,5 рабочего часа, средняя оценка агента 4 из 5, точность категории 50 %. Дополнительно проверены права, пустые дни R3, ошибки диапазона и кода, BOM и десятичная запятая.
- Показатели самообслуживания в R4 не меняются при выборе группы: вопрос задаётся до связи с группой. Нагрузка агента в дашборде учитывает активные обращения во всех его группах, как лимит маршрутизации.

## Подготовка первой беты — эксплуатация и результаты (30.11.2026)

### Сделано

- GitHub Actions для Maven и npm, проверка JaCoCo ≥60 % по пакетам бизнес-логики, профиль мониторинга, конфигурация Compose для HTTPS-прокси, Postman, трассировка FR-01–FR-32 и UC-01–UC-24.
- Команды запуска и сценарий первого показа в README. OpenAPI выгружен с работающего API. Типы фронтенда обновлены.
- Бэкап тестового PostgreSQL восстановлен в отдельную пустую базу одной транзакцией. Восстановлено 80 обращений из проверочной копии.
- Оценка классификации на 48 контролях: правила и mock определили категорию у 45 из 48, приоритет у 24 из 48. Это результат на синтетических данных. Живой LLM-прогон зависит от ключа.

### Версии и проверка

- Java 21, Spring Boot 4.0.9, PostgreSQL 17, Kafka 4.1.2, React 19.3.1, Ant Design 6.6.8, Recharts 3.11.3, Vitest 5.0.5, Playwright 1.64.1, Newman 6.2.2.
- `./mvnw -B verify` — `BUILD SUCCESS`, 282 теста (3 + 195 + 84). Минимальное покрытие бизнес-пакета по строкам — 68,4 % у ticket-service и 90,1 % у AI-сервиса.
- Frontend: `lint`, `typecheck`, 71 тест Vitest, production-сборка Vite.
- Playwright: 5 сценариев через nginx на чистом демо-стенде (55,9 с). Newman: 31 HTTP-запрос, 32 утверждения, 0 ошибок. Smoke: 15 успешных шагов и `SMOKE OK`.
- Синтаксис production-конфигурации: `docker compose -f docker-compose.yml -f docker-compose.prod.yml config --quiet`.
- Стандартная сборка Compose поднялась на отдельном демо-стенде. После замены образов повторно пройдены smoke и два браузерных сценария: база знаний, дашборд и экспорт CSV.
- Prometheus получает метрики обоих сервисов. Grafana загрузила дашборд из восьми панелей, проверка источника данных вернула `OK`.

### Метрики

| Метрики | Источник |
|---|---|
| `tickets_created_total`, `ticket_transitions_total` | `TicketEventPublisher`, после фиксации транзакции |
| `sla_breaches_total` | `SlaMonitorJob`, после проверки и фиксации обращения |
| `tickets_routed_total` | `RoutingService` |
| `outbox_pending` | `OutboxPublisher` |
| `kafka_dlt_messages_total` | Kafka-конфигурация обоих сервисов |
| `ai_requests_total`, `ai_latency_seconds`, `ai_tokens_total` | `AiMetrics` |

На чистом стенде создано 80 обращений, включая 70 исторических. Снимок дашборда показывает 29 активных, из них 16 в срок, 2 под угрозой и 11 с нарушенным SLA. Производственный календарь загрузил 730 дней из isdayoff.ru.

Записи двух сервисов по одной классификации сопоставляются по номеру обращения. Сквозной идентификатор трассировки для Kafka в логах проверенного стенда отсутствует.
