# TicketFlow

Веб-система службы поддержки: приём и обработка обращений, SLA по производственному календарю Республики Беларусь, роли клиентов и сотрудников.

Курсовой проект БГУИР (ИИСиК). Спецификация: `docs/SPEC.md`.

## Стек

Java 21, Spring Boot 4, PostgreSQL 17, Flyway, Apache Kafka 4 (KRaft), React 19 и Recharts. Версии зависимостей зафиксированы в `docs/DEV_NOTES.md`.

## Быстрый старт

```bash
test -f .env || cp .env.example .env
docker compose up --build -d --wait
```

- Интерфейс: http://localhost:8080
- API и Swagger UI: http://localhost:8081/swagger-ui.html
- Проверка живости: http://localhost:8081/actuator/health
- ИИ-сервис: http://localhost:8082/actuator/health
- Kafka UI: http://localhost:8090

Профиль `demo` создаёт 70 исторических обращений, 25 вопросов ассистенту, статьи и демо-пользователей (пароль у всех `Demo1234!`):

| E-mail | Роль |
|---|---|
| `admin@ticketflow.by` | Администратор |
| `supervisor@ticketflow.by` | Руководитель |
| `agent1@ticketflow.by` … `agent5@ticketflow.by` | Агенты |
| `client1@ticketflow.by` … `client4@ticketflow.by` | Клиенты |

## Сценарий первого показа

1. Под `client1@ticketflow.by` откройте «Новое обращение», задайте вопрос «Не могу войти, забыл пароль» и нажмите «Не помогло — создать обращение». Карточка обновится при назначении агента.
2. Под назначенным агентом откройте карточку из «Моих» в очереди. Покажите резюме, категорию и уверенность ИИ. Сгенерируйте и отправьте черновик. Под клиентом ответ появится в карточке и придёт уведомление.
3. Под `supervisor@ticketflow.by` откройте дашборд SLA. Выберите группу, перейдите в проблемное обращение, затем откройте R1 и выгрузите CSV. R4 показывает статистику классификации и самообслуживания на синтетических данных.
4. В базе знаний агент сохраняет черновик, руководитель публикует его, клиент находит статью поиском.

## ИИ-классификация и Kafka

После создания обращение автоматически получает категорию, приоритет, группу и исполнителя: ticket-service пишет событие в outbox, публикует его в Kafka, ai-assistant-service классифицирует текст и возвращает результат, алгоритм маршрутизации выбирает наименее загруженного агента.

Провайдер LLM задаётся в `.env`:

| `AI_PROVIDER` | Что происходит |
|---|---|
| `mock` (по умолчанию) | Детерминированная классификация по ключевым словам, без сети и без ключа |
| `openrouter` | Любой OpenAI-совместимый API: нужны `LLM_BASE_URL`, `LLM_API_KEY`, `LLM_MODEL` |

После смены значения: `docker compose up -d ai-assistant-service`. Если ИИ-сервис недоступен или ответ не пришёл за 60 с, обращение маршрутизируется по правилам.

### ИИ в интерфейсе

- Клиент открывает «Новое обращение», задаёт вопрос ассистенту и получает ответ со статьями. Кнопка «Не помогло — создать обращение» заполняет тему и описание.
- Агент открывает карточку назначенного обращения, проверяет классификацию и при необходимости меняет её. Кнопка «Сгенерировать ответ» добавляет редактируемый черновик в переписку. Клиент видит его после отправки агентом.
- Колокольчик показывает последние уведомления. Нажатие отмечает уведомление прочитанным и открывает карточку обращения.

- Kafka UI: http://localhost:8090 — топики `ticket.ai-analysis.requested`, `ticket.ai-analysis.completed`, `ticket.events` и их `.DLT`.
- Метрики: http://localhost:8081/actuator/prometheus (`tickets_routed_total`, `outbox_pending`, `kafka_dlt_messages_total`), http://localhost:8082/actuator/prometheus (`ai_requests_total`, `ai_latency_seconds`, `ai_tokens_total`).

## Разработка интерфейса

```bash
cd frontend
npm ci
npm run dev
```

Vite проксирует `/api` на `http://localhost:8081`. Для этого backend должен быть уже запущен. Вход через Docker идёт на одном origin `http://localhost:8080`, cookie `refresh_token` остаётся `SameSite=Strict`. Для HTTP-стенда `COOKIE_SECURE=false` (значение по умолчанию в `application.yml`).

## Проверки без Docker Compose

```bash
cd backend && ./mvnw -B verify
```

Резервная копия БД: `scripts/backup.sh`. Для проверки восстановления создайте пустую базу с другим именем и передайте её вторым аргументом: `scripts/restore.sh backups/<файл>.sql имя_пустой_базы`. Восстановление выполняется в одной транзакции.

Проверка API через Newman на запущенном демо-стенде:

```bash
npx --yes newman@6.2.2 run postman/TicketFlow.postman_collection.json \
  -e postman/TicketFlow.local.postman_environment.json --delay-request 350
```

Контрольная выборка для оценки классификации и команды запуска описаны в `docs/eval/README.md`.

## Дымовая проверка

Когда стек уже запущен (`docker compose up -d`), скрипт проходит жизненный цикл обращения под демо-учётками и печатает `PASS` или `FAIL`:

```bash
./scripts/smoke.sh
```

Нужны `curl` и `jq`. Другой адрес API: `BASE_URL=http://localhost:8081 ./scripts/smoke.sh`. Агент первой линии в демо-данных — `agent1@ticketflow.by`.

## Сквозной тест (Playwright)

Проверяет весь стек через nginx на `http://localhost:8080`: вход четырёх ролей, жизненный цикл обращения, переназначение, администрирование, выход, права доступа и обновление токена в двух вкладках. Проверяет также публикацию статьи, отчёты и скачивание CSV. Снимки сохраняются в `docs/screenshots/` или в каталог из `E2E_SCREENSHOTS_DIR`.

```bash
docker compose up --build -d          # стек с демо-данными; пересборка обязательна после правок frontend
cd frontend
npm ci
npx playwright install chromium       # один раз
npm run e2e
```

Другой адрес: `E2E_BASE_URL=http://host:port npm run e2e`. Тест создаёт только собственные данные (обращения с темой `E2E <timestamp>` и сотрудника `e2e-<timestamp>@ticketflow.test`) и ничего не удаляет. Учётные записи сценария: `client1@ticketflow.by`, `client2@ticketflow.by`, `agent1@ticketflow.by`, `supervisor@ticketflow.by`, `admin@ticketflow.by`, пароль `Demo1234!`.

Backend собирается на JDK 21. Если по умолчанию стоит другая версия: `JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./mvnw -B verify`.


## Telegram

Создайте бота через BotFather, добавьте его в чат группы и дайте ему право отправлять сообщения. Чтобы узнать ID чата, отправьте сообщение или команду боту в целевом чате и посмотрите `message.chat.id` в ответе Bot API `getUpdates`. Укажите ID в форме группы администратора, токен в локальном `.env` как `TELEGRAM_BOT_TOKEN`, публичный адрес портала как `APP_PUBLIC_URL`. Перезапустите `ticket-service` и задайте `telegram.enabled=true` в настройках. Уведомления приходят при автоматическом назначении критического обращения и при нарушении срока решения.

## Мониторинг

```bash
docker compose --profile monitoring up -d
```

Prometheus доступен на http://localhost:9090, дашборд Grafana формируется автоматически на http://localhost:3000/d/ticketflow/. Эти порты привязаны к loopback. Пароль администратора Grafana можно задать через `GRAFANA_ADMIN_PASSWORD`.

## Развёртывание за HTTPS-прокси

Перед запуском задайте собственные `POSTGRES_PASSWORD`, `JWT_SECRET`, `INTERNAL_API_KEY`, `CORS_ALLOWED_ORIGINS` и `APP_PUBLIC_URL`. Используйте новый Compose-проект без демо-тома. Переадресуйте внешние HTTPS-запросы на порт frontend, по умолчанию `127.0.0.1:8080`. У остальных контейнеров порты остаются внутри сети Compose. Учётные записи профиля `demo` в этом режиме не создаются.

```bash
docker compose -p ticketflow-prod -f docker-compose.yml -f docker-compose.prod.yml up --build -d --wait
```
