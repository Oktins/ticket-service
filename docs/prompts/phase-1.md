# Этап 1 — Каркас, инфраструктура и ядро backend

> Скопируй этот файл целиком в чат Cursor (режим Agent, модель Opus 5.5).
> Перед началом прочитай `AGENTS.md` и `docs/SPEC.md`: этот этап реализует их части, указанные ниже.

## Цель этапа
Получить работающий backend-фундамент: репозиторий, инфраструктуру в Docker Compose, полную схему БД (все 18 таблиц), аутентификацию с ролями, администрирование справочников, производственный календарь РБ с внешним API, расчёт SLA и полный жизненный цикл обращения через REST API — с тестами.
**Kafka-код, ИИ, маршрутизация, уведомления, отчёты и frontend в этот этап НЕ входят** (Kafka-контейнер в compose уже есть, но приложение его пока не использует).

## Объём работ

### 1. Репозиторий
- `git init` в корне (текущая папка `ticket-service`), `.gitignore` (Java, Maven, Node, macOS, IDE, `.env`, `backups/`).
- `README.md`: что это, стек, быстрый старт (`cp .env.example .env && docker compose up --build`), демо-учётки, ссылки (Swagger, Kafka UI). Короткий, будет дополняться.
- `.env.example` по SPEC §17.
- `docs/DEV_NOTES.md` по формату из `AGENTS.md`.

### 2. Backend: многомодульный Maven-проект `backend/`
- `backend/pom.xml` — parent: Java 21, Spring Boot 4.0.x (последний стабильный патч), управление версиями (MapStruct, springdoc, jjwt/Nimbus, Testcontainers 2.x, WireMock), JaCoCo (`prepare-agent` + `report` на `verify`), Maven Wrapper.
- Модуль `contracts` — пока пустой каркас (пакет `by.ticketflow.contracts`, один `package-info.java`).
- Модуль `ai-assistant-service` — **только каркас**: Spring Boot приложение, Actuator (`/actuator/health`), structured logging, `application.yml`, Dockerfile. Логики нет.
- Модуль `ticket-service` — основная работа этапа (ниже).

### 3. Инфраструктура
- `docker-compose.yml` (корень): `postgres` (postgres:17-alpine, volume, healthcheck `pg_isready`), `kafka` (apache/kafka 4.x, KRaft, 1 брокер; listeners для сети compose и для хоста `localhost:9094`; healthcheck), `kafka-ui` (ghcr.io/kafbat/kafka-ui, порт 8090), `ticket-service` (8081), `ai-assistant-service` (8082). Healthchecks + `depends_on: condition: service_healthy`.
- Многоступенчатые Dockerfile для обоих сервисов (сборка Maven → `eclipse-temurin:21-jre`), запуск от не-root пользователя.
- `scripts/backup.sh` и `scripts/restore.sh` (pg_dump / psql через `docker compose exec`).

### 4. ticket-service: общая часть (`common`)
- Конфигурация: `application.yml` (профили `default`, `demo`, `test`), `spring.jpa.open-in-view=false`, `ddl-auto=validate`, structured logging ECS, Actuator (`health` с liveness и readiness, `info`, `prometheus`), бин `Clock` (Europe/Minsk для календарных расчётов, сущности хранят `Instant`).
- `GlobalExceptionHandler` → Problem Details (SPEC §11): поля `code`, `errors[]`, `traceId`; маппинг иерархии `BusinessException`, ошибок валидации, `AccessDenied`, `OptimisticLock`.
- Общий DTO страницы `PageResponse<T>` и whitelist полей сортировки (произвольная сортировка запрещена).
- springdoc-openapi: схема безопасности Bearer JWT, группы API, описание на русском; Swagger UI `/swagger-ui.html`. Скрипт `scripts/export-openapi.sh` сохраняет `/v3/api-docs` в `docs/api/openapi.json`.
- Spring Cache + Caffeine: категории, SLA-политики, дни календаря, настройки (с инвалидацией при изменении).

### 5. База данных
- `V1__init_schema.sql` — **все 18 таблиц** из SPEC §6.1 со всеми PK, FK (с ON DELETE, где указано), UNIQUE, CHECK, индексами (включая уникальный индекс по `lower(email)`, частичный индекс по `resolution_due_at`, GIN по `search_vector`), sequence `ticket_number_seq`, генерируемый столбец `search_vector`. Комментарии `COMMENT ON TABLE/COLUMN` на русском для всех таблиц и ключевых полей (пойдут в ПЗ).
- `V2__reference_data.sql` — справочные данные SPEC §6.3 (роли, 4 группы, 8 категорий с описаниями, ключевые слова с весами, 4 SLA-политики, системные настройки).
- JPA-сущности для таблиц, нужных на этапе: roles, users, refresh_tokens, support_groups, group_members, categories, category_keywords, sla_policies, business_calendar, tickets (`@Version`), ticket_comments, ticket_history, ticket_feedback, knowledge_articles (`search_vector` — `insertable=false, updatable=false`), system_settings. Для остальных (ai_suggestions, notifications, outbox_events) сущности можно отложить до этапа 3, но таблицы создаются в V1.

### 6. Модуль `auth` + `user` (FR-01…03, SPEC §12)
- `POST /auth/register`, `/login`, `/refresh`, `/logout`, `GET /auth/me`.
- Access JWT HS256 (15 мин, claims `sub`, `email`, `role`), секрет из `JWT_SECRET` (проверка длины ≥ 32 байт при старте).
- Refresh: 256 бит случайных данных, Base64Url, в БД — SHA-256; cookie `refresh_token` (HttpOnly, SameSite=Strict, Path=/api/v1/auth, Secure — настраиваемо); ротация при каждом `/refresh`; повторное использование отозванного токена → отзыв всего `family_id` + 401.
- BCrypt(10); блокированный пользователь не может войти, его JWT отклоняется (проверка статуса через кэш с коротким TTL или запрос к БД).
- Ограничение попыток входа: 5 неудач за 15 мин на e-mail → 429.
- `last_login_at` обновляется.

### 7. Модуль `admin` (FR-25…28) и справочники
- Пользователи: список (поиск, фильтр по роли и статусу, пагинация), создание сотрудника (роль AGENT, SUPERVISOR или ADMIN), изменение ФИО и роли, блокировка и разблокировка (с отзывом токенов). Нельзя заблокировать себя и последнего активного ADMIN.
- Группы поддержки: CRUD, добавление и удаление участников (только AGENT и SUPERVISOR).
- Категории: CRUD, `PUT /admin/categories/{id}/keywords` (полная замена списка, валидация веса 1..5). Деактивация вместо удаления, если на категорию ссылаются обращения.
- SLA-политики: просмотр и изменение (валидация `resolution > first_response`).
- Настройки: `GET /admin/settings`, `PUT /admin/settings/{key}` с проверкой типа значения.
- Публичные для авторизованных: `GET /categories` (активные), `GET /support-groups` (AGENT+).

### 8. Модули `calendar` и `sla` (FR-07, FR-16, FR-27; алгоритм 2)
- `ProductionCalendarClient` (порт) + `IsDayOffClient` (адаптер, `RestClient`): `GET https://isdayoff.ru/api/getdata?year={y}&cc=by&pre=1`; connect timeout 3 с, read timeout 10 с, 2 повтора с backoff только для сетевых ошибок и 5xx; разбор строки (`0` → WORKING, `1` → NON_WORKING, `2` → SHORTENED, `4` → WORKING), длина ответа = число дней года; коды `100`, `101`, `199` → `ExternalServiceUnavailableException`. Базовый URL — в конфигурации (для WireMock).
- **Перед реализацией выполни реальный запрос** `curl "https://isdayoff.ru/api/getdata?year=2026&cc=by&pre=1"` (если сеть доступна), сверь формат с SPEC и сохрани ответ как фикстуру `src/test/resources/wiremock/isdayoff-2026-by.txt`. Результат проверки запиши в DEV_NOTES.
- `BusinessCalendarService`: тип дня с кэшем; при отсутствии данных за год — попытка синхронизации, при неудаче — DEFAULT (сб/вс нерабочие) без падения бизнес-операции; синхронизация года через admin API; ручное переопределение дня (`source=MANUAL` не перезаписывается синхронизацией); при старте приложения асинхронно обеспечить наличие текущего и следующего года.
- `SlaCalculator` — строго по SPEC §8 (алгоритм 2): `addBusinessMinutes`, `businessMinutesBetween`; рабочее окно 09:00–18:00, SHORTENED 09:00–17:00, зона Europe/Minsk. Javadoc на русском.
- `SlaService`: назначение политики по приоритету и расчёт `first_response_due_at`, `resolution_warning_at`, `resolution_due_at`; пауза (`sla_paused_at`) и сдвиг сроков при `RESUME`; пересчёт при смене приоритета.

### 9. Модуль `ticket` (FR-06, 08…17, 20, 23; SPEC §5 и §11)
- `TicketStateMachine` (domain) — таблица переходов SPEC §5 с проверкой роли и условий; `IllegalTransitionException` → 409. Javadoc на русском.
- `POST /tickets` (CLIENT): валидация, номер `TF-XXXXXX` из sequence, статус NEW, приоритет MEDIUM, расчёт SLA, история CREATED. Если клиент указал категорию — устанавливаются категория и группа по умолчанию (полноценная маршрутизация появится на этапе 3).
- `GET /tickets` — фильтры и `scope` из SPEC §11 (JPA Specifications), пагинация, whitelist сортировки (`createdAt`, `updatedAt`, `resolutionDueAt`, `priority`, `status`, `number`). Видимость: CLIENT — только свои; AGENT — обращения своих групп (`scope=mine|group|unassigned`); SUPERVISOR и ADMIN — все.
- `GET /tickets/{id}` — проверка доступа (чужое обращение для клиента → 404); клиенту не отдаются INTERNAL-комментарии и служебная история.
- `POST /tickets/{id}/transitions` — все действия SPEC §5, кроме автоматических системных (ASSIGN от системы будет на этапе 3). Обязательные комментарии и причины проверяются.
- `POST /tickets/{id}/take`, `POST /tickets/{id}/assign` (проверка членства в группе; лимит нагрузки из настроек).
- `POST /tickets/{id}/escalate` — смена группы, сброс исполнителя, статус NEW, `escalation_level + 1`, история ESCALATED (повторная автоматическая маршрутизация — этап 3).
- `PATCH /tickets/{id}/classification` — ручная смена категории и/или приоритета с причиной; пересчёт SLA при смене приоритета; история.
- Комментарии: `GET/POST /tickets/{id}/comments` — PUBLIC/INTERNAL (INTERNAL только для персонала); первый PUBLIC-комментарий персонала устанавливает `first_responded_at`; комментарий клиента в WAITING_CUSTOMER выполняет авто-RESUME.
- `GET /tickets/{id}/history`.
- `POST /tickets/{id}/feedback` (FR-12).
- Все изменения обращения и записи истории — в одной транзакции; `@Version` + обработка конфликта → 409 `OPTIMISTIC_LOCK`.
- Бизнес-логи INFO по SPEC §13.

### 10. Демо-данные (профиль `demo`, `DemoDataSeeder`, идемпотентно)
- Пользователи из SPEC §6.4 (пароль `Demo1234!`), распределение агентов по группам (один агент — в двух группах), руководитель — член всех групп.
- 12 опубликованных и 2 черновые статьи БЗ с осмысленным русским содержанием (3–6 абзацев) по категориям: сброс пароля, настройка VPN, двухфакторная аутентификация, не приходит почта, настройка почты на телефоне, медленный интернет, замена картриджа, установка ПО по заявке, оплата счёта и акт сверки, статус работ при аварии, доступ к общим папкам, перенос данных на новый ноутбук.
- 8–10 обращений в разных статусах с перепиской и историей — для ручной проверки API (большой исторический набор появится на этапе 4).

### 11. Тесты (обязательно)
- Unit: `SlaCalculatorTest` (все 5 примеров SPEC §8 + граничные случаи), `TicketStateMachineTest` (каждый разрешённый переход и минимум 10 запрещённых, проверки ролей), `JwtServiceTest`, `RefreshTokenServiceTest` (ротация, повторное использование → отзыв семейства), `IsDayOffResponseParserTest`.
- Интеграционные (Testcontainers PostgreSQL 17, общий `AbstractIntegrationTest`):
  `FlywayMigrationIT` (миграции применяются, `ddl-auto=validate` проходит, справочники на месте);
  `AuthFlowIT` (регистрация → вход → refresh → повтор старого refresh → 401 и отзыв семейства → logout; заблокированный пользователь; 429 после 5 неудач);
  `TicketLifecycleIT` (create → take → start → wait_customer → комментарий клиента авто-resume → resolve → close; reopen; cancel; недопустимый переход → 409; сроки SLA сдвинулись после паузы);
  `TicketAccessIT` (клиент не видит чужие → 404; агент чужой группы → 403; INTERNAL не видны клиенту);
  `TicketQueryIT` (фильтры, scope, пагинация, сортировка, запрещённое поле сортировки → 400);
  `CalendarSyncIT` с WireMock (успешная синхронизация из фикстуры; ответ `101`; `199`; таймаут → DEFAULT и бизнес-операция не падает; MANUAL-день не перезаписывается).
- `./mvnw -B verify` зелёный, JaCoCo-отчёт формируется.

## Критерии приёмки (проверяются ревью)
1. `cp .env.example .env && docker compose up --build -d` — все контейнеры `healthy`; `GET http://localhost:8081/actuator/health` → UP; Swagger UI открывается и содержит все эндпоинты этапа с описаниями на русском; Kafka UI открывается на 8090.
2. В БД 18 таблиц, ограничения и комментарии соответствуют SPEC §6.1; справочники заполнены.
3. Вход под каждой демо-ролью работает; refresh-ротация и обнаружение повторного использования работают; RBAC не пускает к чужим данным.
4. Полный жизненный цикл обращения выполняется через Swagger или curl; сроки SLA рассчитываются по календарю РБ (видно на примере обращения, созданного в пятницу вечером или накануне праздника).
5. `POST /admin/calendar/sync?year=2026` загружает календарь из isdayoff.ru; при недоступности сервиса система продолжает работать.
6. Все тесты зелёные; классы алгоритмов покрыты unit-тестами и имеют Javadoc на русском.
7. Обновлён `docs/DEV_NOTES.md` (сделано, версии, отклонения, как проверить), экспортирован `docs/api/openapi.json`, сделан коммит и тег `phase-1`.

## В конце ответа выведи
- краткий отчёт: что сделано, что отложено и почему;
- фактические версии ключевых зависимостей;
- список отклонений от SPEC (или «нет»);
- команды для проверки.
