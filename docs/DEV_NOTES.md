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
