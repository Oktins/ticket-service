# AGENTS.md — правила для ИИ-агента, разрабатывающего TicketFlow

> С 31.10.2026 агент — Claude Code (см. также `CLAUDE.md`). Этапы 1–2b выполнены Cursor; каталог `.cursor/` больше не используется.

## Контекст
Это курсовой проект студента БГУИР по дисциплине «Интегрированные информационные системы и компоненты».
Тема: «Программное средство реализации тикет-сервиса с интеграцией ИИ-ассистента и системы управления обращениями».
Код пишет ИИ-агент (ты), проектирование и пояснительную записку ведёт отдельный архитектор (Claude). После каждого этапа код проверяется по чек-листу требований задания, поэтому **точность следования спецификации важнее «красоты» решений**.

## Главные документы (прочитай перед любой работой)
1. `docs/SPEC.md` — **единственный источник правды**: роли, UC, ФТ, жизненный цикл, модель данных, API, Kafka, алгоритмы, безопасность, тесты.
2. `docs/prompts/phase-N.md` — задание текущего этапа с критериями приёмки.
3. `docs/DEV_NOTES.md` — журнал, который ведёшь ты (формат ниже).

## Золотые правила
1. **Не выходи за рамки этапа.** Делай то, что указано в `phase-N.md`, полностью и качественно; не начинай фичи следующих этапов.
2. **Не меняй контракт молча.** Названия таблиц и полей, эндпоинты, события Kafka, статусы и действия — строго как в SPEC. Если что-то невозможно или явно ошибочно, сделай разумно и запиши в `DEV_NOTES.md` → «Отклонения от SPEC» с причиной.
3. **Никаких заглушек в реализованных фичах.** Если фича входит в этап, она работает от UI или API до БД. `TODO` допустимы только для фич будущих этапов.
4. **Всё запускается без IDE:** `docker compose up --build` из корня репозитория.
5. **Тесты — часть фичи.** Фича без тестов, требуемых этапом, не считается готовой.
6. **Секреты не коммитятся.** Только `.env.example`. Пароли, токены и ПДн не логируются.
7. **Перед завершением этапа:** `cd backend && ./mvnw -B verify` (зелёный), `cd frontend && npm run build && npm test` (если фронтенд затронут), `docker compose up --build` поднимается, health = UP. Затем обнови `DEV_NOTES.md`.

## Стек (фиксированные решения)
| Область | Решение |
|---|---|
| Язык и сборка backend | Java 21 (LTS), Maven (wrapper `mvnw`), многомодульный проект `backend/` |
| Фреймворк | **Spring Boot 4.0.x** (последний стабильный патч на момент создания). Учитывай: модульные стартеры Boot 4 (`spring-boot-starter-webmvc`, `spring-boot-starter-flyway`, `spring-boot-starter-kafka` и т. д.), Jackson 3 (`tools.jackson.*`), Hibernate 7, Spring Framework 7 (`RestClient`, встроенные `@Retryable` и `@ConcurrencyLimit` через `@EnableResilientMethods`) |
| Данные | Spring Data JPA (Hibernate 7) + нативные SQL-запросы для отчётов; PostgreSQL 17; Flyway (+ `flyway-database-postgresql`) |
| Безопасность | Spring Security 7, JWT (библиотека jjwt или Nimbus — выбери одну и запиши в DEV_NOTES), BCrypt |
| Интеграции | Spring Kafka 4 (Apache Kafka 4.x KRaft), `RestClient` для HTTP; **без Spring AI** (интеграция с LLM — прозрачный HTTP-клиент) |
| Маппинг и утилиты | MapStruct; Lombok разрешён **только** `@Getter`, `@Setter`, `@RequiredArgsConstructor`, `@Builder`, `@Slf4j` (не `@Data` на сущностях); DTO — Java `record` |
| API-документация | springdoc-openapi (версия, совместимая с Boot 4), Swagger UI |
| Кэш | Spring Cache + Caffeine |
| Наблюдаемость | Actuator, Micrometer (Prometheus registry), Micrometer Tracing, structured logging (ECS) |
| Тесты | JUnit 5, Mockito, AssertJ, Testcontainers 2.x (PostgreSQL, Kafka), WireMock, Awaitility, JaCoCo |
| Frontend | React 19 + TypeScript (strict) + Vite; React Router; TanStack Query (серверное состояние); Zustand (сессия и UI-состояние); React Hook Form + Zod; Ant Design 6 + `@ant-design/icons`; Recharts (этап 4); клиент API на `fetch` (без axios); типы API генерируются `openapi-typescript`; dayjs (локаль ru, часовой пояс Europe/Minsk); Vitest + React Testing Library + msw; Playwright (e2e); ESLint + Prettier |
| Инфраструктура | Docker, Docker Compose, nginx (раздача SPA + proxy `/api`), Prometheus, Grafana, Kafka UI (`ghcr.io/kafbat/kafka-ui`), GitHub Actions |

Точные использованные версии всех ключевых зависимостей фиксируй в `DEV_NOTES.md` → «Версии» (это требование задания: в ПЗ указываются фактические версии).

## Структура репозитория
```
ticket-service/                  ← корень репозитория
├── AGENTS.md  README.md  docker-compose.yml  .env.example  .gitignore
├── .github/workflows/ci.yml
├── backend/
│   ├── pom.xml                  ← parent (packaging pom), модули ниже
│   ├── contracts/               ← общие record-классы событий Kafka и внутренних DTO
│   ├── ticket-service/          ← основной сервис (порт 8081)
│   └── ai-assistant-service/    ← ИИ-сервис (порт 8082)
├── frontend/                    ← Vite + React + TS (+ Dockerfile, nginx.conf)
├── infra/                       ← prometheus.yml, grafana/provisioning, скрипты
├── scripts/                     ← backup.sh, restore.sh
├── postman/                     ← коллекция запросов (этап 4)
└── docs/                        ← SPEC.md, DEV_NOTES.md, prompts/, api/openapi.json, diagrams/
```

## Архитектура backend
Базовый пакет: `by.ticketflow.ticket` (ticket-service), `by.ticketflow.ai` (ai-assistant-service), `by.ticketflow.contracts`.

ticket-service — **модульный монолит**. Модули — подпакеты верхнего уровня: `auth`, `user`, `ticket`, `sla`, `calendar`, `routing`, `assistant`, `knowledge`, `notification`, `report`, `admin`, `outbox`, `common`.
Внутри модуля — слои:
```
<module>/
  api/             ← @RestController, request/response record DTO, мапперы MapStruct
  application/     ← сервисы use case (@Service, @Transactional), оркестрация, проверки прав
  domain/          ← JPA-сущности, enum, доменные сервисы и правила (TicketStateMachine, SlaCalculator, RuleBasedClassifier)
  infrastructure/  ← Spring Data репозитории, внешние клиенты, Kafka-продюсеры и консьюмеры, планировщики
```
Правила слоёв:
- Контроллер: только приём и валидация DTO, вызов сервиса, маппинг ответа. **Никакой бизнес-логики и репозиториев в контроллерах.**
- Бизнес-правила — в `domain` и `application`. Доменные классы алгоритмов (`SlaCalculator`, `TicketStateMachine`, `RuleBasedClassifier`, `PiiMasker`, `LlmResponseParser`) не зависят от Spring Web и легко тестируются без контекста.
- Доступ к данным — только через репозитории в `infrastructure`.
- Внешние API — за интерфейсами-портами (`LlmClient`, `ProductionCalendarClient`, `TelegramNotifier`) с адаптерами (паттерн Adapter); выбор LLM-провайдера — паттерн Strategy.
- Только constructor injection (`@RequiredArgsConstructor`), без `@Autowired` на полях.
- Модули общаются через публичные сервисы `application` или доменные события, а не через чужие репозитории.
- Транзакции — на уровне `application`; изменения обращения + `ticket_history` + `outbox_events` атомарны (одна транзакция).
- Исключения: иерархия `BusinessException` (`NotFoundException`, `AccessDeniedBusinessException`, `IllegalTransitionException`, `BusinessRuleViolationException`, `ExternalServiceUnavailableException`) → единый `GlobalExceptionHandler` → Problem Details (SPEC §11).

Паттерны, которые должны явно присутствовать в коде (их описывает ПЗ): **State / Finite State Machine** (`TicketStateMachine`), **Strategy** (`LlmClient`: `OpenAiCompatibleLlmClient`, `MockLlmClient`; классификаторы), **Adapter** (клиенты внешних API), **Transactional Outbox**, **Observer / Publish-Subscribe** (события Kafka), **Repository**, **Builder** (сборка промптов и DTO).

## Соглашения по коду
- Имена классов, методов и полей — на английском; комментарии и Javadoc ключевых классов алгоритмов — на русском (листинги пойдут в приложение ПЗ, поэтому код алгоритмов должен быть читаемым и прокомментированным).
- Javadoc на русском обязателен для: `SlaCalculator`, `BusinessCalendarService`, `RoutingService`, `RuleBasedClassifier`, `TicketStateMachine`, `SlaMonitorJob`, `OutboxPublisher`, `PiiMasker`, `LlmResponseParser`, `PromptBuilder`.
- Время: `Instant` в сущностях, `ZoneId.of("Europe/Minsk")` для календарных расчётов; `Clock` внедряется бином (тесты подменяют время).
- Деньги не используются. Перечисления — Java `enum`, в БД `VARCHAR` + `CHECK`.
- Конфигурация — `application.yml` + `@ConfigurationProperties` (record); всё зависящее от окружения — через переменные среды.
- Логи: `log.info("Ticket {} assigned to user {} by {}", number, assigneeId, method)` — без ПДн и тел запросов к LLM.
- Миграции Flyway неизменяемы после коммита: новые изменения — новой версией `V{n}__description.sql`.

## Тесты
- Unit-тесты — для каждого класса алгоритмов и правил (SPEC §16). Используй фиксированный `Clock`.
- Интеграционные — с Testcontainers (общий базовый класс `AbstractIntegrationTest` с singleton-контейнерами PostgreSQL и Kafka и `@DynamicPropertySource`). **H2 не использовать.**
- Внешние HTTP API в тестах — только через WireMock; реальные внешние вызовы в тестах запрещены.
- Именование: `methodName_condition_expectedResult` или `@DisplayName` на русском.
- JaCoCo подключён в parent pom; отчёт формируется на `verify`.

## Frontend
- Структура (фактическая, после этапа 2): `src/app` (роутер, провайдеры, layout, страницы 403/404), `src/api` (клиент `client.ts`, сессия, сгенерированный `schema.d.ts`, типы), `src/features/<область>` (`auth`, `tickets`, `admin`; новые области — отдельными папками), `src/components` (общие), `src/lib` (форматирование, метки, правила, `availableActions`), `e2e/` (Playwright).
- API-клиент: `fetch` с базой `/api/v1`; access-токен только в памяти (Zustand, без persist); при 401 — один общий `/auth/refresh` на пачку запросов, между вкладками сериализуется через Web Locks; повторный 401 — выход. Тестовых крючков в боевом коде нет.
- Защищённые маршруты по ролям; меню зависит от роли.
- Все тексты интерфейса — на русском; даты — `DD.MM.YYYY HH:mm`.
- Схемы Zod повторяют ограничения backend.
- Dev: Vite proxy `/api` → `http://localhost:8081`.

## Git
- Conventional Commits: `feat(ticket): ...`, `fix(sla): ...`, `test(routing): ...`, `chore(infra): ...`, `docs: ...`.
- Коммить логическими шагами в течение этапа; в конце этапа — тег `phase-N`.

## `docs/DEV_NOTES.md` — формат (дописывай в конец, по этапам)
```
## Этап N — <название> (<дата>)
### Сделано
- ...
### Версии
- Spring Boot x.y.z, Java 21, PostgreSQL 17.x, Kafka 4.x, React x, Ant Design x, ...
### Отклонения от SPEC
- <что и почему> (или «нет»)
### Как проверить
- команды, URL, демо-учётки
### Известные ограничения
- ...
```
