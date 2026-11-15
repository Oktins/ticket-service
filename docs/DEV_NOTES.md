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

