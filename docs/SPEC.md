# TicketFlow — спецификация программного средства

> **Единственный источник правды** для кода (Cursor) и пояснительной записки (Claude).
> Тема курсовой работы: «Программное средство реализации тикет-сервиса с интеграцией ИИ-ассистента и системы управления обращениями».
> Дисциплина: ИИСиК, БГУИР, 2026. Версия спецификации: 1.6 (30.11.2026, этапы 4 и 4b; список изменений — в конце файла, раздел «История изменений»).
>
> Правило: любое отклонение от спецификации в коде фиксируется в `docs/DEV_NOTES.md` (раздел «Отклонения»), а в спецификацию вносится только после согласования.

---

## 1. Назначение и границы

**TicketFlow** — веб-система службы поддержки (service desk) компании — поставщика ИТ-услуг. Она автоматизирует приём, классификацию, маршрутизацию, обработку и закрытие обращений клиентов, контроль сроков (SLA) и аналитику. ИИ-ассистент на основе большой языковой модели (LLM) помогает клиенту и агенту.

**Предметная область:** обращения клиентов по ИТ-услугам — доступы и учётные записи, сеть и интернет, электронная почта, оборудование, программное обеспечение, биллинг, недоступность сервисов, консультации.

**Вне рамок курсовой** (направления развития к диплому): приём обращений из e-mail и мессенджеров, вложения файлов, векторный поиск (pgvector, RAG), прогнозирование нагрузки, мультитенантность.

### 1.1 Глоссарий
| Термин | Значение |
|---|---|
| Обращение (тикет) | Зарегистрированный запрос клиента с номером вида `TF-000123` |
| Агент | Специалист поддержки, член одной или нескольких групп поддержки |
| Группа поддержки | Линия или направление (например, «Инфраструктура»), к которому маршрутизируются обращения |
| SLA-политика | Нормативные сроки первого ответа и решения в рабочих минутах для каждого приоритета |
| Рабочие минуты | Минуты внутри рабочего времени 09:00–18:00 (Europe/Minsk) рабочих дней по производственному календарю РБ; в предпраздничный (сокращённый) день — 09:00–17:00 |
| ИИ-подсказка | Результат работы ИИ-ассистента: классификация, черновик ответа или ответ самообслуживания |
| Маршрутизация | Выбор группы и исполнителя для обращения |
| Эскалация | Передача обращения в другую группу либо повышение приоритета при нарушении SLA |

---

## 2. Роли и права (RBAC)

| Код роли | Название | Кратко |
|---|---|---|
| `CLIENT` | Клиент | Свои обращения, переписка, подтверждение и переоткрытие, оценка, база знаний (только опубликованные статьи), ИИ-ассистент |
| `AGENT` | Агент поддержки | Обращения своих групп, взятие в работу, статусы, комментарии (в т. ч. внутренние), ИИ-подсказки, эскалация, черновики статей БЗ |
| `SUPERVISOR` | Руководитель поддержки | Всё, что может агент, по всем группам + переназначение, дашборд SLA, отчёты, публикация и архивирование статей БЗ |
| `ADMIN` | Администратор | Пользователи и роли, группы, категории, ключевые слова, SLA-политики, производственный календарь, системные настройки. В работу с обращениями не вмешивается, но просматривает всё и видит отчёты |

Пользователь имеет **одну** роль. Регистрироваться самостоятельно может только `CLIENT`; сотрудников создаёт `ADMIN`.

---

## 3. Варианты использования

Звёздочкой (*) отмечены операции, не сводящиеся к CRUD.

| ID | Название | Актор | Связанные ФТ |
|---|---|---|---|
| UC-01 | Зарегистрироваться и войти в систему | Клиент (вход — все роли) | FR-01…03 |
| UC-02* | Получить ответ ИИ-ассистента по базе знаний до создания обращения | Клиент | FR-04, FR-05 |
| UC-03 | Создать обращение | Клиент | FR-06, FR-07 |
| UC-04 | Отслеживать свои обращения | Клиент | FR-08, FR-09 |
| UC-05 | Вести переписку по обращению | Клиент, агент | FR-10 |
| UC-06* | Подтвердить решение или переоткрыть обращение | Клиент | FR-11 |
| UC-07 | Оценить качество обслуживания | Клиент | FR-12 |
| UC-08 | Работать с очередью обращений | Агент | FR-13 |
| UC-09* | Взять обращение в работу | Агент | FR-14 |
| UC-10* | Изменить статус обращения | Агент | FR-15…17 |
| UC-11* | Принять или скорректировать ИИ-классификацию | Агент | FR-18 |
| UC-12* | Сгенерировать ИИ-черновик ответа | Агент | FR-19 |
| UC-13* | Эскалировать обращение в другую группу | Агент, руководитель | FR-20 |
| UC-14 | Вести статьи базы знаний | Агент, руководитель | FR-21 |
| UC-15* | Контролировать соблюдение SLA | Руководитель | FR-22 |
| UC-16* | Перераспределить обращения | Руководитель | FR-23 |
| UC-17* | Сформировать отчёты и экспортировать их | Руководитель, администратор | FR-24 |
| UC-18 | Управлять пользователями и ролями | Администратор | FR-25 |
| UC-19 | Управлять справочниками (группы, категории, SLA) | Администратор | FR-26 |
| UC-20* | Синхронизировать производственный календарь и настроить интеграции | Администратор | FR-27, FR-28 |
| UC-21* | Автоматически классифицировать и маршрутизировать обращение | Система | FR-29 |
| UC-22* | Автоматически контролировать SLA и эскалировать | Система (планировщик) | FR-30 |
| UC-23* | Уведомлять участников | Система | FR-31 |
| UC-24* | Автоматически закрывать решённые обращения | Система (планировщик) | FR-32 |

---

## 4. Функциональные требования

| ID | Требование (система должна…) | UC |
|---|---|---|
| FR-01 | Регистрировать клиента: e-mail уникален (без учёта регистра); пароль 8–64 символа, минимум 1 буква и 1 цифра; ФИО 2–150 символов | UC-01 |
| FR-02 | Аутентифицировать по e-mail и паролю; выдавать access JWT (15 мин) и refresh-токен (7 дней) в httpOnly-cookie; заблокированному пользователю отказывать | UC-01 |
| FR-03 | Обновлять токены с ротацией refresh-токена; при повторном использовании отозванного токена отзывать всё семейство; выполнять выход (отзыв токена) | UC-01 |
| FR-04* | По тексту вопроса находить до 3 релевантных опубликованных статей БЗ (полнотекстовый поиск PostgreSQL) и формировать ответ ИИ-ассистента на их основе | UC-02 |
| FR-05* | Фиксировать оценку полезности ответа («помогло / не помогло»); при «не помогло» открывать форму обращения, предзаполненную текстом вопроса | UC-02 |
| FR-06 | Создавать обращение (тема 5–200, описание 10–5000 символов, категория — необязательная подсказка клиента) со статусом `NEW` и уникальным номером `TF-XXXXXX` | UC-03 |
| FR-07* | Рассчитывать сроки первого ответа, предупреждения и решения по SLA-политике приоритета в рабочих минутах с учётом производственного календаря РБ (алгоритм 2) | UC-03, UC-21 |
| FR-08 | Показывать клиенту его обращения с поиском (номер, тема), фильтрами (статус, приоритет, категория, период), сортировкой и пагинацией | UC-04 |
| FR-09 | Показывать карточку обращения: реквизиты, сроки и состояние SLA, публичную переписку, хронологию статусов | UC-04 |
| FR-10 | Добавлять публичный комментарий; комментарий клиента к обращению в `WAITING_CUSTOMER` автоматически возвращает его в `IN_PROGRESS`; первый публичный комментарий агента фиксирует время первого ответа | UC-05 |
| FR-11* | Позволять клиенту подтвердить решение (`RESOLVED → CLOSED`) или переоткрыть обращение с обязательной причиной (`RESOLVED → IN_PROGRESS`, счётчик переоткрытий +1) | UC-06 |
| FR-12 | Принимать одну оценку 1–5 с необязательным комментарием (до 1000 символов) для обращения в `RESOLVED` или `CLOSED` | UC-07 |
| FR-13 | Предоставлять агенту очередь с вкладками «Мои», «Группа», «Неназначенные», фильтрами, сортировкой по сроку решения и цветовой индикацией SLA | UC-08 |
| FR-14* | Позволять агенту взять неназначенное обращение своей группы при условии, что его активная нагрузка меньше лимита | UC-09 |
| FR-15* | Менять статус только по разрешённым переходам конечного автомата (раздел 5) с проверкой роли и записью в историю | UC-10 |
| FR-16* | Приостанавливать таймер SLA при переходе в `WAITING_CUSTOMER` и при возобновлении сдвигать сроки на число приостановленных рабочих минут | UC-10 |
| FR-17 | Поддерживать внутренние комментарии (`INTERNAL`), невидимые клиенту | UC-10 |
| FR-18* | Показывать ИИ-анализ (резюме, тональность, предложенные категория и приоритет, уверенность) и позволять принять, отклонить или скорректировать его; корректировка пересчитывает SLA и маршрутизацию | UC-11 |
| FR-19* | По запросу агента генерировать черновик ответа с учётом переписки и статей БЗ; черновик публикуется только после подтверждения или редактирования агентом | UC-12 |
| FR-20* | Эскалировать обращение в другую группу с обязательной причиной: исполнитель сбрасывается, уровень эскалации +1, выполняется повторная маршрутизация внутри новой группы | UC-13 |
| FR-21 | Создавать и редактировать статьи БЗ (агент — черновик, руководитель — публикация и архивирование); клиентам видны только опубликованные | UC-14 |
| FR-22* | Формировать дашборд SLA: количество активных обращений по состояниям SLA, список «под угрозой» и «нарушено», активная нагрузка по агентам | UC-15 |
| FR-23* | Позволять руководителю переназначить обращение агенту той же группы (с проверкой членства) | UC-16 |
| FR-24* | Формировать отчёты R1–R4 (раздел 10) за период с фильтром по группе и экспортировать их в CSV (UTF-8 с BOM, разделитель `;`) | UC-17 |
| FR-25 | Создавать сотрудников, менять роль и ФИО, блокировать и разблокировать пользователей (блокировка отзывает все refresh-токены) | UC-18 |
| FR-26 | Управлять группами и их составом, категориями (с группой по умолчанию и ключевыми словами с весами), SLA-политиками | UC-19 |
| FR-27* | Загружать производственный календарь РБ за год из внешнего API isdayoff.ru и позволять вручную переопределить тип дня | UC-20 |
| FR-28 | Хранить и изменять системные настройки: ИИ включён, порог автоприменения ИИ, лимит нагрузки агента, Telegram-уведомления включены | UC-20 |
| FR-29* | Автоматически классифицировать и маршрутизировать новое обращение гибридным способом «ИИ + правила» с выбором наименее загруженного агента (алгоритм 1) | UC-21 |
| FR-30* | Ежеминутно контролировать SLA: при 80 % срока — состояние «под угрозой» и уведомление; при 100 % — «нарушено», повышение приоритета на 1 уровень, уведомление руководителей группы и Telegram (алгоритм 3) | UC-22 |
| FR-31* | Создавать уведомления в приложении по событиям обращения и отправлять в Telegram-чат группы уведомления о критичных обращениях и нарушениях SLA | UC-23 |
| FR-32* | Автоматически закрывать обращения, находящиеся в `RESOLVED` более 3 рабочих дней | UC-24 |

---

## 5. Жизненный цикл обращения

**Статусы:** `NEW`, `ASSIGNED`, `IN_PROGRESS`, `WAITING_CUSTOMER`, `RESOLVED`, `CLOSED`, `CANCELLED`.
**Приоритеты:** `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`.
**Состояние SLA (`sla_status`):** `ON_TRACK`, `AT_RISK`, `BREACHED`, `MET`.

Переходы задаются **действиями** (`action`). Реализуются в доменном классе `TicketStateMachine`: таблица переходов плюс проверка роли и условий. Всё, что не разрешено таблицей, отклоняется с HTTP 409 и кодом `ILLEGAL_TRANSITION`.

| Действие | Из | В | Кто | Условия и побочные эффекты |
|---|---|---|---|---|
| `ASSIGN` (система или руководитель) | NEW, ASSIGNED, IN_PROGRESS, WAITING_CUSTOMER | NEW → ASSIGNED; в остальных статусах статус **не меняется** | система, SUPERVISOR | исполнитель — активный агент, член группы обращения; для переназначения (UC-16) работающего обращения новый исполнитель заменяет прежнего; история `ASSIGNED` с прежним и новым исполнителем; событие `TicketAssigned` |
| `TAKE` | NEW | ASSIGNED | AGENT | член группы обращения; нагрузка < лимита |
| `START` | ASSIGNED | IN_PROGRESS | исполнитель | — |
| `WAIT_CUSTOMER` | IN_PROGRESS | WAITING_CUSTOMER | исполнитель | обязателен публичный комментарий-вопрос; `sla_paused_at = now` |
| `RESUME` | WAITING_CUSTOMER | IN_PROGRESS | исполнитель или автоматически по комментарию клиента | сроки сдвигаются на приостановленные рабочие минуты |
| `RESOLVE` | IN_PROGRESS | RESOLVED | исполнитель | обязателен публичный комментарий с решением; `resolved_at`; `sla_status = MET`, если не `BREACHED` |
| `CLOSE` | RESOLVED | CLOSED | клиент-автор или система (автозакрытие) | `closed_at` |
| `REOPEN` | RESOLVED | IN_PROGRESS | клиент-автор | обязательна причина; `reopen_count + 1`; `resolved_at = null` |
| `CANCEL` | NEW, ASSIGNED | CANCELLED | клиент-автор | обязательна причина |
| `ESCALATE` | NEW, ASSIGNED, IN_PROGRESS | NEW | AGENT (исполнитель), SUPERVISOR | новая группа ≠ текущей; исполнитель = null; `escalation_level + 1`; повторная маршрутизация |

`CLOSED` и `CANCELLED` — финальные статусы. Каждый переход пишет запись в `ticket_history` и событие в outbox (транзакционно, в одной транзакции с изменением обращения).

---

## 6. Модель данных (PostgreSQL 17, схема `public`, 18 таблиц)

Общие правила:
- Миграции только через Flyway (`db/migration/V1__init_schema.sql`, `V2__reference_data.sql`, …).
- Перечисления хранятся как `VARCHAR` + `CHECK` (не PG ENUM — проще миграции и маппинг в JPA через `@Enumerated(STRING)`).
- Время — `TIMESTAMPTZ`; даты календаря — `DATE`.
- Денормализация не допускается; структура в 3НФ.

### 6.1 Таблицы

**1. `roles`** — справочник ролей
| Поле | Тип | Ограничения |
|---|---|---|
| id | SMALLSERIAL | PK |
| code | VARCHAR(20) | NOT NULL, UNIQUE, CHECK in (CLIENT, AGENT, SUPERVISOR, ADMIN) |
| name | VARCHAR(100) | NOT NULL |
| description | VARCHAR(255) | |

**2. `users`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| email | VARCHAR(255) | NOT NULL; уникальный индекс по `lower(email)` |
| password_hash | VARCHAR(100) | NOT NULL (BCrypt) |
| full_name | VARCHAR(150) | NOT NULL |
| phone | VARCHAR(30) | |
| role_id | SMALLINT | NOT NULL, FK → roles(id) |
| status | VARCHAR(20) | NOT NULL DEFAULT 'ACTIVE', CHECK in (ACTIVE, BLOCKED) |
| last_login_at | TIMESTAMPTZ | |
| created_at, updated_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |

**3. `refresh_tokens`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| user_id | BIGINT | NOT NULL, FK → users ON DELETE CASCADE; индекс |
| token_hash | VARCHAR(64) | NOT NULL, UNIQUE (SHA-256 от токена в hex; сам токен не хранится). Принято в этапе 1 вместо CHAR(64): Hibernate 7 при `validate` не сопоставляет `bpchar` со `String` |
| family_id | UUID | NOT NULL; индекс (семейство ротации) |
| expires_at | TIMESTAMPTZ | NOT NULL |
| revoked_at | TIMESTAMPTZ | |
| replaced_by_id | BIGINT | FK → refresh_tokens(id) |
| user_agent | VARCHAR(255) | |
| ip_address | VARCHAR(45) | |
| created_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |

**4. `support_groups`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| name | VARCHAR(100) | NOT NULL, UNIQUE |
| description | VARCHAR(500) | |
| telegram_chat_id | VARCHAR(50) | чат группы для уведомлений |
| is_active | BOOLEAN | NOT NULL DEFAULT true |
| created_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |

**5. `group_members`** — состав групп (M:N users ↔ support_groups)
| Поле | Тип | Ограничения |
|---|---|---|
| group_id | BIGINT | FK → support_groups ON DELETE CASCADE |
| user_id | BIGINT | FK → users ON DELETE CASCADE |
| joined_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |
| | | PK (group_id, user_id); индекс (user_id) |
Членами групп могут быть только AGENT и SUPERVISOR (проверка в сервисе).

**6. `categories`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| code | VARCHAR(50) | NOT NULL, UNIQUE (латиница, например `NETWORK`) |
| name | VARCHAR(100) | NOT NULL, UNIQUE |
| description | VARCHAR(500) | используется в промпте ИИ |
| default_group_id | BIGINT | NOT NULL, FK → support_groups |
| is_active | BOOLEAN | NOT NULL DEFAULT true |

**7. `category_keywords`** — ключевые слова для классификации по правилам
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| category_id | BIGINT | NOT NULL, FK → categories ON DELETE CASCADE |
| keyword | VARCHAR(100) | NOT NULL (нижний регистр; основа слова, например `парол`) |
| weight | SMALLINT | NOT NULL DEFAULT 1, CHECK 1..5 |
| | | UNIQUE (category_id, keyword) |

**8. `sla_policies`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| priority | VARCHAR(10) | NOT NULL, UNIQUE, CHECK in (LOW, MEDIUM, HIGH, CRITICAL) |
| name | VARCHAR(100) | NOT NULL |
| first_response_minutes | INT | NOT NULL, CHECK > 0 |
| resolution_minutes | INT | NOT NULL, CHECK > first_response_minutes |
| is_active | BOOLEAN | NOT NULL DEFAULT true |
Значения по умолчанию (рабочие минуты): CRITICAL 30 / 240; HIGH 60 / 540; MEDIUM 240 / 1620; LOW 480 / 2700.

**9. `business_calendar`** — производственный календарь РБ
| Поле | Тип | Ограничения |
|---|---|---|
| calendar_date | DATE | PK |
| day_type | VARCHAR(12) | NOT NULL, CHECK in (WORKING, NON_WORKING, SHORTENED) |
| source | VARCHAR(10) | NOT NULL, CHECK in (ISDAYOFF, DEFAULT, MANUAL) |
| synced_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |

**10. `tickets`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| number | VARCHAR(20) | NOT NULL, UNIQUE (`'TF-' \|\| lpad(nextval('ticket_number_seq')::text, 6, '0')`) |
| subject | VARCHAR(200) | NOT NULL |
| description | TEXT | NOT NULL |
| status | VARCHAR(20) | NOT NULL, CHECK (статусы раздела 5) |
| priority | VARCHAR(10) | NOT NULL DEFAULT 'MEDIUM', CHECK |
| channel | VARCHAR(20) | NOT NULL DEFAULT 'PORTAL', CHECK in (PORTAL, AI_ASSISTANT) |
| client_id | BIGINT | NOT NULL, FK → users |
| category_id | BIGINT | FK → categories (null до классификации) |
| group_id | BIGINT | FK → support_groups |
| assignee_id | BIGINT | FK → users |
| sla_policy_id | BIGINT | FK → sla_policies |
| first_response_due_at | TIMESTAMPTZ | |
| resolution_warning_at | TIMESTAMPTZ | момент 80 % срока решения |
| resolution_due_at | TIMESTAMPTZ | |
| first_responded_at | TIMESTAMPTZ | |
| first_response_breached | BOOLEAN | NOT NULL DEFAULT false |
| sla_status | VARCHAR(10) | NOT NULL DEFAULT 'ON_TRACK', CHECK |
| sla_paused_at | TIMESTAMPTZ | не null, пока статус WAITING_CUSTOMER |
| sla_paused_minutes | INT | NOT NULL DEFAULT 0, CHECK >= 0 — накопленные за всё время рабочие минуты пауз (миграция V3) |
| escalation_level | SMALLINT | NOT NULL DEFAULT 0, CHECK >= 0 |
| reopen_count | SMALLINT | NOT NULL DEFAULT 0, CHECK >= 0 |
| assigned_at, resolved_at, closed_at | TIMESTAMPTZ | |
| version | BIGINT | NOT NULL DEFAULT 0 (оптимистическая блокировка `@Version`) |
| created_at, updated_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |
CHECK: `resolved_at IS NULL OR resolved_at >= created_at`; `closed_at IS NULL OR closed_at >= created_at`.
Индексы: (client_id, created_at DESC); (group_id, status); (assignee_id, status); (status, resolution_due_at); (category_id); (created_at); частичный индекс `(resolution_due_at) WHERE status IN ('NEW','ASSIGNED','IN_PROGRESS')`.

**11. `ticket_comments`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| ticket_id | BIGINT | NOT NULL, FK → tickets ON DELETE CASCADE |
| author_id | BIGINT | FK → users (null = системное сообщение) |
| body | TEXT | NOT NULL, длина 1–10000 |
| visibility | VARCHAR(10) | NOT NULL, CHECK in (PUBLIC, INTERNAL) |
| source | VARCHAR(10) | NOT NULL DEFAULT 'MANUAL', CHECK in (MANUAL, AI_DRAFT, SYSTEM) |
| ai_suggestion_id | BIGINT | FK → ai_suggestions (черновик, на основе которого написан комментарий) |
| created_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |
Индекс (ticket_id, created_at).

**12. `ticket_history`** — журнал событий обращения (аудит)
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| ticket_id | BIGINT | NOT NULL, FK → tickets ON DELETE CASCADE |
| event_type | VARCHAR(30) | NOT NULL, CHECK in (CREATED, STATUS_CHANGED, ASSIGNED, PRIORITY_CHANGED, CATEGORY_CHANGED, ESCALATED, SLA_WARNING, SLA_BREACHED, AI_APPLIED, REOPENED) |
| old_value | VARCHAR(100) | |
| new_value | VARCHAR(100) | |
| actor_id | BIGINT | FK → users (null = система) |
| comment | VARCHAR(1000) | |
| created_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |
Индекс (ticket_id, created_at).

**13. `ai_suggestions`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| ticket_id | BIGINT | FK → tickets ON DELETE CASCADE (NULL только для SELF_SERVICE) |
| requested_by | BIGINT | FK → users |
| type | VARCHAR(20) | NOT NULL, CHECK in (CLASSIFICATION, REPLY_DRAFT, SELF_SERVICE) |
| status | VARCHAR(15) | NOT NULL, CHECK in (PENDING, APPLIED, ACCEPTED, MODIFIED, REJECTED, FAILED) |
| question | TEXT | вопрос клиента (SELF_SERVICE) |
| suggested_category_id | BIGINT | FK → categories |
| suggested_priority | VARCHAR(10) | CHECK |
| sentiment | VARCHAR(10) | CHECK in (POSITIVE, NEUTRAL, NEGATIVE) |
| summary | TEXT | |
| generated_text | TEXT | черновик ответа / ответ самообслуживания |
| confidence | NUMERIC(4,3) | CHECK 0..1 |
| helpful | BOOLEAN | оценка клиента (SELF_SERVICE) |
| provider | VARCHAR(30) | openrouter / mock / rules |
| model | VARCHAR(100) | |
| latency_ms | INT | |
| prompt_tokens, completion_tokens | INT | |
| error_message | VARCHAR(1000) | |
| source_event_id | UUID | UNIQUE (идемпотентность потребителя Kafka) |
| decided_by | BIGINT | FK → users |
| decided_at, created_at | TIMESTAMPTZ | created_at NOT NULL DEFAULT now() |
CHECK: `(type = 'SELF_SERVICE') = (ticket_id IS NULL)`. Индекс (ticket_id, type, created_at DESC). Для SELF_SERVICE начальный статус `PENDING`. Автор вопроса может один раз поставить оценку: `helpful=true` переводит подсказку в `ACCEPTED`, `false` — в `REJECTED`. Повторная оценка возвращает 409.

**14. `knowledge_articles`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| title | VARCHAR(200) | NOT NULL |
| content | TEXT | NOT NULL |
| category_id | BIGINT | FK → categories |
| status | VARCHAR(10) | NOT NULL DEFAULT 'DRAFT', CHECK in (DRAFT, PUBLISHED, ARCHIVED) |
| author_id | BIGINT | NOT NULL, FK → users |
| published_at | TIMESTAMPTZ | |
| search_vector | TSVECTOR | `GENERATED ALWAYS AS (setweight(to_tsvector('russian', coalesce(title,'')), 'A') \|\| setweight(to_tsvector('russian', coalesce(content,'')), 'B')) STORED`; GIN-индекс |
| created_at, updated_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |

**15. `notifications`**
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| recipient_id | BIGINT | NOT NULL, FK → users ON DELETE CASCADE |
| ticket_id | BIGINT | FK → tickets ON DELETE CASCADE |
| type | VARCHAR(30) | NOT NULL, CHECK in (TICKET_CREATED, TICKET_ASSIGNED, STATUS_CHANGED, NEW_COMMENT, SLA_WARNING, SLA_BREACHED, TICKET_ESCALATED) |
| title | VARCHAR(200) | NOT NULL |
| message | VARCHAR(1000) | NOT NULL |
| is_read | BOOLEAN | NOT NULL DEFAULT false |
| source_event_id | UUID | идемпотентность |
| created_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |
| read_at | TIMESTAMPTZ | |
UNIQUE (source_event_id, recipient_id). Индекс (recipient_id, is_read, created_at DESC).

**16. `ticket_feedback`** — оценка качества (1:1 с tickets)
| Поле | Тип | Ограничения |
|---|---|---|
| id | BIGSERIAL | PK |
| ticket_id | BIGINT | NOT NULL, UNIQUE, FK → tickets ON DELETE CASCADE |
| rating | SMALLINT | NOT NULL, CHECK 1..5 |
| comment | VARCHAR(1000) | |
| created_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |

**17. `outbox_events`** — transactional outbox для Kafka
| Поле | Тип | Ограничения |
|---|---|---|
| id | UUID | PK (= eventId события) |
| aggregate_type | VARCHAR(50) | NOT NULL (TICKET) |
| aggregate_id | BIGINT | NOT NULL |
| event_type | VARCHAR(50) | NOT NULL |
| topic | VARCHAR(100) | NOT NULL |
| payload | JSONB | NOT NULL |
| status | VARCHAR(10) | NOT NULL DEFAULT 'NEW', CHECK in (NEW, PUBLISHED, FAILED) |
| attempts | INT | NOT NULL DEFAULT 0 |
| last_error | VARCHAR(1000) | |
| created_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |
| published_at | TIMESTAMPTZ | |
| next_attempt_at | TIMESTAMPTZ | NOT NULL DEFAULT now() — не раньше этого момента публикатор повторит отправку (миграция V4) |
Индексы: (status, created_at); (status, next_attempt_at).

**18. `system_settings`** — настройки, изменяемые администратором
| Поле | Тип | Ограничения |
|---|---|---|
| setting_key | VARCHAR(100) | PK |
| setting_value | VARCHAR(500) | NOT NULL |
| value_type | VARCHAR(10) | NOT NULL, CHECK in (BOOLEAN, INTEGER, DECIMAL, STRING) |
| description | VARCHAR(255) | |
| updated_by | BIGINT | FK → users |
| updated_at | TIMESTAMPTZ | NOT NULL DEFAULT now() |
Ключи: `ai.enabled` (true), `ai.auto_apply_threshold` (0.75), `ai.analysis_timeout_seconds` (60), `routing.max_active_tickets_per_agent` (15), `telegram.enabled` (false), `tickets.auto_close_business_days` (3).

### 6.2 Связи (кратко для ER)
roles 1—N users; users 1—N refresh_tokens; users M—N support_groups (через group_members); support_groups 1—N categories (default_group); categories 1—N category_keywords; users(client) 1—N tickets; users(assignee) 1—N tickets; categories 1—N tickets; support_groups 1—N tickets; sla_policies 1—N tickets; tickets 1—N ticket_comments / ticket_history / ai_suggestions / notifications; tickets 1—0..1 ticket_feedback; categories 1—N knowledge_articles; users 1—N knowledge_articles; ai_suggestions 1—N ticket_comments (черновики); users 1—N notifications.

### 6.3 Справочные данные (миграция `V2__reference_data.sql`)
- **Роли:** 4 (раздел 2).
- **Группы:** «Первая линия», «Инфраструктура и сеть», «Прикладная поддержка», «Биллинг».
- **Категории** (код → группа): `ACCESS` Доступ и учётные записи → Первая линия; `NETWORK` Сеть и интернет → Инфраструктура; `EMAIL` Электронная почта → Прикладная; `HARDWARE` Оборудование → Инфраструктура; `SOFTWARE` Программное обеспечение → Прикладная; `BILLING` Биллинг и оплата → Биллинг; `OUTAGE` Недоступность сервиса → Инфраструктура; `GENERAL` Консультация и прочее → Первая линия.
- **Ключевые слова:** 6–10 основ на категорию, с весами (например, ACCESS: парол 3, логин 2, доступ 2, учетн 2, заблокир 3, вход 1, двухфактор 3).
- **SLA-политики:** 4 (раздел 6.1, табл. 8).
- **Системные настройки:** раздел 6.1, табл. 18.

### 6.4 Демо-данные (профиль `demo`, класс `DemoDataSeeder`, идемпотентно)
Пользователи (пароль у всех `Demo1234!`): `admin@ticketflow.by`, `supervisor@ticketflow.by`, 5 агентов, распределённых по группам (один агент состоит в двух группах), 4 клиента. 12 опубликованных и 2 черновые статьи БЗ. 60–80 исторических обращений за последние 30 дней в разных статусах, с перепиской, историей, оценками и ИИ-подсказками — чтобы отчёты и дашборд были содержательными. Исторический набор создаёт `DemoHistorySeeder`: 70 синтетических обращений за 30 дней и 25 вопросов ассистенту. Данные пишутся одной транзакцией без outbox. При наличии от 50 исторических обращений загрузка пропускается.

### 6.5 Ключевые запросы со связанными данными (для ПЗ, ≥5)
Q1 очередь агента (tickets ⋈ categories ⋈ users ⋈ support_groups, фильтры и сортировка); Q2 активная нагрузка агентов группы (group_members ⋈ users ⟕ tickets, GROUP BY); Q3 отчёт R1 SLA по группам и приоритетам; Q4 отчёт R2 эффективность агентов (tickets ⋈ users ⟕ ticket_feedback); Q5 отчёт R4 эффективность ИИ (ai_suggestions ⋈ tickets); Q6 полнотекстовый поиск опубликованных статей по `search_vector` с русской конфигурацией PostgreSQL. Слова вопроса очищаются от пунктуации, дедублируются и соединяются через `or` для `websearch_to_tsquery`. Результат ранжируется по `ts_rank`, поддерживает фильтр по категории и содержит текстовую выдержку.

---

## 7. Архитектура

### 7.1 Компоненты
| Компонент | Ответственность |
|---|---|
| `frontend` (SPA) | React + TypeScript; маршрутизация по ролям; работает с ticket-service через REST |
| `ticket-service` | Модульный монолит: auth, users, tickets, sla, routing, knowledge, assistant (клиент ИИ-сервиса), notifications, reports, admin, outbox. Единственный владелец БД |
| `ai-assistant-service` | Stateless-сервис: потребляет запросы на анализ из Kafka, вызывает LLM, публикует результаты; предоставляет синхронный REST для черновиков ответа и самообслуживания. Своей БД нет |
| PostgreSQL 17 | Хранилище ticket-service |
| Apache Kafka 4.x (KRaft, 1 брокер) | Асинхронный обмен |
| Kafka UI (kafbat) | Просмотр топиков и сообщений при демонстрации |
| nginx (в контейнере frontend) | Раздача SPA, reverse proxy `/api` → ticket-service (единый origin для httpOnly-cookie) |
| Prometheus, Grafana (профиль `monitoring`) | Сбор и отображение метрик |

### 7.2 Внешние системы
| Система | Протокол | Назначение | Отказоустойчивость |
|---|---|---|---|
| OpenRouter (`https://openrouter.ai/api/v1/chat/completions`) | HTTPS REST, OpenAI-совместимый, `Authorization: Bearer` | LLM: классификация, резюме, черновики, самообслуживание | таймаут 30 с, 2 повтора на 429/5xx/таймаут с backoff; при неудаче — резервный режим (правила), статус `FAILED` или `provider=rules` |
| isdayoff.ru (`https://isdayoff.ru/api/getdata?year=YYYY&cc=by&pre=1`) | HTTPS GET, ответ — строка цифр по дням года: `0` рабочий, `1` нерабочий, `2` сокращённый, `4` рабочий (особый). Ошибки: `100` неверная дата, `101` нет данных, `199` ошибка сервиса | Производственный календарь РБ | кэш в `business_calendar`; если данных нет — суббота и воскресенье считаются выходными (`source=DEFAULT`). **Формат проверить реальным запросом и сохранить ответ как фикстуру для WireMock** |
| Telegram Bot API (`https://api.telegram.org/bot{token}/sendMessage`) | HTTPS REST | Уведомления в чат группы: новое CRITICAL-обращение, нарушение SLA | включается переменной `TELEGRAM_BOT_TOKEN` и настройкой `telegram.enabled`; ошибки логируются и не влияют на бизнес-операцию |

Провайдер LLM выбирается переменной `AI_PROVIDER` = `openrouter` | `mock`. `mock` — детерминированный (по ключевым словам) и работает офлайн; используется в тестах и как резерв на защите. Базовый URL и модель задаются переменными `LLM_BASE_URL`, `LLM_MODEL`, `LLM_API_KEY`, поэтому можно подключить любой OpenAI-совместимый провайдер (Groq, xAI, локальная Ollama).

### 7.3 Синхронное взаимодействие ticket-service → ai-assistant-service
- `POST /internal/v1/ai/reply-draft`. Запрос: `{ticketId, subject, description, conversation:[{authorRole: CLIENT|AGENT, text}], articles:[{id, title, excerpt}]}`. Ответ: `{text, usedArticleIds:[...], provider, model, latencyMs, promptTokens, completionTokens}`.
- `POST /internal/v1/ai/self-service`. Запрос: `{question, articles:[...]}`. Ответ: `{answer, confidence, suggestCreateTicket, usedArticleIds, provider, model, latencyMs}`.
- Аутентификация сервис-сервис: заголовок `X-Internal-Api-Key` (общий секрет из env).
- Клиент `RestClient`: connect timeout 2 с, read timeout 35 с, 2 повтора с backoff 1 с → 2 с только для сетевых ошибок и 5xx. При недоступности → HTTP 503 `AI_UNAVAILABLE` пользователю, UI предлагает ответить вручную.

### 7.4 Kafka
| Топик | Ключ | Производитель | Потребитель | События |
|---|---|---|---|---|
| `ticket.ai-analysis.requested` | ticketId | ticket-service (через outbox) | ai-assistant-service (group `ai-assistant`) | `AiAnalysisRequested` |
| `ticket.ai-analysis.completed` | ticketId | ai-assistant-service | ticket-service (group `ticket-routing`) | `AiAnalysisCompleted` |
| `ticket.events` | ticketId | ticket-service (через outbox) | ticket-service (group `ticket-notifications`) | `TicketCreated`, `TicketAssigned`, `TicketStatusChanged`, `TicketCommentAdded`, `TicketEscalated`, `SlaWarning`, `SlaBreached` |
| `*.DLT` | — | DeadLetterPublishingRecoverer | просмотр в Kafka UI, метрика | неуспешно обработанные сообщения |

- 3 партиции, replication factor 1 (учебный стенд); топики создаются бинами `NewTopic`.
- Сериализация JSON. Общие классы событий (Java records) — в Maven-модуле `contracts`.
- Конверт события: `{eventId: UUID, eventType, occurredAt, version: 1, payload: {...}}`.
- `AiAnalysisRequested.payload`: `{ticketId, number, subject, description, categories:[{id, code, name, description}], priorities:[LOW..CRITICAL]}`.
- `AiAnalysisCompleted.payload`: `{requestEventId, ticketId, status: SUCCESS|FAILED, categoryId, priority, sentiment, summary, confidence, provider, model, latencyMs, promptTokens, completionTokens, errorMessage}`.
- События `ticket.events` имеют общие поля `{ticketId, number, clientId, groupId, assigneeId, priority, actorId}` (`actorId = null` — система) и поля по типу:

| Событие | Дополнительные поля |
|---|---|
| `TicketCreated` | — |
| `TicketAssigned` | `previousAssigneeId`; `routingMethod`: `AI`, `RULES`, `TAKE` или `MANUAL` |
| `TicketStatusChanged` | `oldStatus`, `newStatus`, `action` — действие раздела 5 или `CLASSIFY` (обращение возвращено в `NEW` из-за смены категории, см. алгоритм 1) |
| `TicketCommentAdded` | `commentId`, `visibility`, `authorRole` |
| `TicketEscalated` | `fromGroupId`, `toGroupId` |
| `SlaWarning`, `SlaBreached` | `kind`: `FIRST_RESPONSE` или `RESOLUTION`; `dueAt` |

  Тема обращения, описание и тексты комментариев в `ticket.events` не передаются: уведомлениям они не нужны, а это лишние ПДн в брокере.
- **Надёжность:** продюсер `acks=all`, `enable.idempotence=true`; outbox-публикатор раз в 2 с отправляет `NEW`-записи, у которых наступило `next_attempt_at`, пачкой до 50 штук (`FOR UPDATE SKIP LOCKED`); при ошибке `attempts + 1` и следующая попытка через `min(2^attempts, 300)` с; после 10 попыток — `FAILED` и лог ERROR. Потребители: `DefaultErrorHandler` с `ExponentialBackOff` (3 повтора, 1 → 2 → 4 с), затем `DeadLetterPublishingRecoverer` → `<topic>.DLT`; ошибки десериализации и валидации (не повторяемые) сразу уходят в DLT. **Идемпотентность:** `ai_suggestions.source_event_id` и `notifications(source_event_id, recipient_id)` уникальны; дубликат игнорируется.
- Трассировка: `traceId` передаётся в заголовках Kafka (Micrometer Observation включена для `KafkaTemplate` и listener-контейнеров).

### 7.5 Сквозной сценарий (UC-03 + UC-21)
1. Клиент заполняет форму → SPA `POST /api/v1/tickets`.
2. ticket-service проверяет JWT и роль, валидирует DTO; в **одной транзакции** сохраняет обращение (`NEW`, приоритет `MEDIUM`), рассчитывает SLA (алгоритм 2), пишет `ticket_history(CREATED)`, outbox `TicketCreated` и, если `ai.enabled`, outbox `AiAnalysisRequested`. Возвращает 201.
3. Outbox-публикатор отправляет события в Kafka.
4. ai-assistant-service получает `AiAnalysisRequested` → маскирует ПДн → строит промпт → вызывает OpenRouter → разбирает и проверяет JSON → публикует `AiAnalysisCompleted` (при ошибке — `status=FAILED`).
5. ticket-service (`ticket-routing`) сохраняет `ai_suggestions(CLASSIFICATION)` (идемпотентно) и запускает **алгоритм 1** → категория, приоритет, пересчёт SLA, группа, исполнитель → история, outbox `TicketAssigned`.
6. ticket-service (`ticket-notifications`) получает события → уведомления в приложении (клиенту и исполнителю), при CRITICAL — Telegram.
7. Клиент видит в карточке категорию, статус и исполнителя; агент видит обращение в очереди с ИИ-резюме.
**Резерв:** если `ai.enabled=false` — маршрутизация по правилам выполняется сразу после коммита. Если результат ИИ не пришёл за `ai.analysis_timeout_seconds`, `RoutingFallbackJob` (раз в 30 с) маршрутизирует такие обращения по правилам.

### 7.6 Уведомления в приложении (потребитель `ticket-notifications`)
Автор действия уведомление о своём действии не получает. Исключение — `TicketCreated`: это подтверждение клиенту, что обращение зарегистрировано.

| Событие | Кому | Тип |
|---|---|---|
| `TicketCreated` | клиенту | `TICKET_CREATED` |
| `TicketAssigned` | новому исполнителю; клиенту — только при первом назначении | `TICKET_ASSIGNED` |
| `TicketStatusChanged` | клиенту, если действие сотрудника или системы; исполнителю, если действие клиента (`REOPEN`, `CANCEL`, `CLOSE`, автоматический `RESUME`) | `STATUS_CHANGED` |
| `TicketCommentAdded` | `PUBLIC` — другой стороне (клиент ↔ исполнитель); `INTERNAL` — исполнителю, если автор не он | `NEW_COMMENT` |
| `TicketEscalated` | руководителям новой группы | `TICKET_ESCALATED` |
| `SlaWarning` | исполнителю, а если его нет — руководителям группы | `SLA_WARNING` |
| `SlaBreached` | исполнителю (если нет — руководителям группы) и руководителям группы | `SLA_BREACHED` |
| перегрузка группы (алгоритм 1, шаг 7) | руководителям группы, один раз на пару (обращение, группа): `source_event_id` — UUID v3 от строки `overload:{ticketId}:{groupId}` | `TICKET_ESCALATED` |

Руководители группы — активные пользователи с ролью `SUPERVISOR` из `group_members` группы; если таких нет — все активные `SUPERVISOR`. Заголовок и текст — на русском, с номером обращения и без ПДн клиента. Идемпотентность: `INSERT … ON CONFLICT (source_event_id, recipient_id) DO NOTHING`.

---

## 8. Алгоритмы

### Алгоритм 1. Гибридная классификация и маршрутизация (`RoutingService`)
Вход: обращение; результат ИИ (может отсутствовать или иметь `FAILED`); настройки.
1. Если результат ИИ `SUCCESS` и `confidence ≥ ai.auto_apply_threshold` и категория существует и активна → категория и приоритет из ИИ; подсказка `APPLIED`; метод = `AI`.
2. Иначе — **классификация по правилам** (`RuleBasedClassifier`): текст = тема + описание в нижнем регистре, `ё → е`; для каждой категории score = Σ weight по ключевым словам, входящим в текст как подстрока; категория = argmax score (при равенстве — меньший id); если max = 0 → категория, которую клиент указал при создании (если она активна), иначе `GENERAL`. Приоритет: маркеры критичности (`не работает у всех`, `авария`, `полностью недоступ`, `простой`) → `CRITICAL`; маркеры срочности (`срочно`, `не работает`, `ошибка оплаты`) → `HIGH`; иначе `MEDIUM`. Если подсказка ИИ существует, но ниже порога, она остаётся `PENDING` для решения агента. Метод = `RULES`.
3. Если приоритет изменился — пересчитать сроки SLA (алгоритм 2) от `created_at` с учётом прошедших пауз.
4. Группа = `category.default_group_id` (если обращение не эскалировано вручную в другую группу).
5. Кандидаты = активные (`status=ACTIVE`) пользователи с ролью `AGENT` из `group_members` группы.
6. Для каждого кандидата: нагрузка = число обращений со статусом `ASSIGNED`, `IN_PROGRESS`, `WAITING_CUSTOMER`.
7. Отбросить кандидатов с нагрузкой ≥ `routing.max_active_tickets_per_agent`. Если никого не осталось → обращение остаётся `NEW` в очереди группы, руководителям группы — уведомление о перегрузке; конец.
8. Выбрать кандидата с минимальной нагрузкой; при равенстве — того, у кого `max(assigned_at)` раньше (давно не получал обращений); затем по меньшему id.
9. Назначить: `ASSIGN`, `assigned_at = now`; история (`AI_APPLIED`/`CATEGORY_CHANGED`/`PRIORITY_CHANGED`/`ASSIGNED`); outbox `TicketAssigned`; метрика `tickets_routed_total{method}`.
Всё выполняется в одной транзакции; при `OptimisticLockException` — 1 повтор.

Уточнения (версия 1.3):
- **Позднее применение.** Если результат ИИ пришёл, когда обращение уже не `NEW` или уже назначено (агент взял его раньше), подсказка сохраняется как `PENDING` для решения агента, маршрутизация не выполняется.
- **Резервная джоба** (`RoutingFallbackJob`) берёт обращения `NEW` без исполнителя старше `ai.analysis_timeout_seconds`. Если категорию уже определяли ИИ, агент или эскалация, выполняются только шаги 4–9; иначе — классификация по правилам и шаги 3–9. Так же подхватываются обращения, оставшиеся без исполнителя из-за перегрузки или после эскалации.
- **Эскалация (FR-20).** После смены группы в той же транзакции выполняются шаги 5–9 внутри новой группы; категория не меняется, группа по категории эскалированную не переопределяет.
- **Смена классификации (FR-18).** Если новая категория ведёт в другую группу, а обращение в статусе `NEW` или `ASSIGNED` и не эскалировано вручную — группа меняется, исполнитель сбрасывается и назначается заново в новой группе (шаги 5–9), счётчик эскалации не растёт; назначенное обращение при этом возвращается в `NEW` (событие `TicketStatusChanged` с `action = CLASSIFY`) и сразу назначается. Для `IN_PROGRESS` и `WAITING_CUSTOMER` меняются только категория, приоритет и сроки: в другую группу такое обращение переводит только эскалация.
- **Назначение системой** допустимо только из `NEW`; значение `routingMethod` повторного назначения после эскалации и смены классификации — `RULES`.

### Алгоритм 2. Расчёт сроков SLA по производственному календарю (`SlaCalculator`, `BusinessCalendarService`)
Функция `addBusinessMinutes(start, minutes)`:
1. `t = start` в зоне Europe/Minsk; `remaining = minutes`.
2. Получить тип дня `t.date` (кэш → БД → при отсутствии года загрузка из isdayoff → иначе DEFAULT: сб/вс выходные).
3. Если день `NON_WORKING` → перейти к началу следующего дня, шаг 2.
4. Рабочее окно: `[09:00, 18:00]`, для `SHORTENED` — `[09:00, 17:00]`.
5. Если `t < open` → `t = open`; если `t ≥ close` → следующий день, шаг 2.
6. `available = close − t` (в минутах). Если `remaining ≤ available` → вернуть `t + remaining`.
7. Иначе `remaining −= available`, `t` = начало следующего дня, шаг 2.
Функция `businessMinutesBetween(a, b)` — аналогично, суммой пересечений с рабочими окнами (используется для паузы и отчётов).
Применение (единое правило для создания, смены приоритета и возобновления): пусть `P = tickets.sla_paused_minutes` — накопленные рабочие минуты пауз. Тогда `first_response_due_at = add(created_at, policy.first_response + P)`, `resolution_warning_at = add(created_at, round(0.8 × policy.resolution) + P)`, `resolution_due_at = add(created_at, policy.resolution + P)`. При `RESUME`: `paused = businessMinutesBetween(sla_paused_at, now)`; `sla_paused_minutes += paused`; `sla_paused_at = null`; все три срока **пересчитываются по формуле выше** (а не сдвигаются условно). Так срок, попавший внутрь окна паузы, корректно сдвигается, а смена приоритета после пауз не теряет их. Часы SLA считаются остановленными, пока обращение в `WAITING_CUSTOMER`.
Контрольный пример (обязателен в unit-тесте и в интеграционном тесте; оба понедельник и вторник — рабочие дни): обращение создано в понедельник 10:00, политика решения 240 мин, поэтому срок решения — понедельник 14:00. В понедельник 11:00 обращение переходит в `WAITING_CUSTOMER`, во вторник 11:00 клиент отвечает и обращение возобновляется. Пауза = понедельник 11:00–18:00 (420 мин) + вторник 09:00–11:00 (120 мин) = 540 рабочих минут. Новый срок решения = `add(понедельник 10:00, 240 + 540 = 780)`: понедельник 10:00–18:00 даёт 480 мин, остаток 300 мин от вторника 09:00 — **вторник 14:00**. Проверка здравым смыслом: до паузы израсходован 1 рабочий час, остаток 3 часа от возобновления во вторник 11:00 — тоже вторник 14:00. Ожидаемое значение в тесте — эта константа, записанная вручную, а не результат вызова тестируемого кода. Старая логика в этом примере не сдвигала срок (понедельник 14:00 уже в прошлом на момент возобновления), и обращение сразу становилось просроченным.
Тестовые примеры (обязательны в unit-тестах): пятница 17:30 + 60 мин → понедельник 09:30; день перед праздником (SHORTENED) 16:30 + 60 мин → следующий рабочий день 09:30; старт в выходной; старт до 09:00; пауза через выходные.

### Алгоритм 3. Мониторинг SLA и автоэскалация (`SlaMonitorJob`, раз в 60 с, ShedLock не нужен — один экземпляр)
Для обращений со статусом `NEW`, `ASSIGNED`, `IN_PROGRESS` (не на паузе):
1. Если `first_responded_at IS NULL` и `now ≥ first_response_due_at` и `first_response_breached = false` → `first_response_breached = true`, уведомление исполнителю (или группе, если исполнителя нет).
2. Если `now ≥ resolution_due_at` и `sla_status ≠ BREACHED` → `sla_status = BREACHED`; приоритет +1 уровень (если не CRITICAL), `escalation_level + 1`; история `SLA_BREACHED`; outbox `SlaBreached` → уведомления исполнителю и руководителям, Telegram-чат группы; метрика `sla_breaches_total{kind}`. При автоэскалации сроки сохраняются.
3. Иначе если `now ≥ resolution_warning_at` и `sla_status = ON_TRACK` → `AT_RISK`; история `SLA_WARNING`; outbox `SlaWarning` → уведомление исполнителю.
Обработка пачками по 100 обращений, каждое — в отдельной транзакции. После пересчёта сроков `AT_RISK` возвращается в `ON_TRACK`, если новое предупреждение позже текущего времени. Статус `BREACHED` сохраняется.

### Резервный алгоритм 4. Конечный автомат статусов (`TicketStateMachine`) — раздел 5.
### Служебный: автозакрытие (`AutoCloseJob`, раз в час) — `RESOLVED` дольше `tickets.auto_close_business_days` рабочих дней → `CLOSE` от имени системы с публичным комментарием и уведомлением. Метод `addBusinessDays` сохраняет местное время в N-й следующий рабочий день. Старт вне рабочего окна переносится к началу следующего рабочего дня.

---

## 9. ИИ-ассистент (ai-assistant-service)

- **Маскирование ПДн** (`PiiMasker`) перед отправкой в LLM: e-mail → `[EMAIL]`, телефоны (`+375…`, `80…`, международные) → `[PHONE]`, номера карт (13–19 цифр) → `[CARD]`. Покрыть unit-тестами.
- **Классификация.** System prompt на русском: роль «ассистент первой линии поддержки»; список категорий (`id`, `code`, `name`, `description`); строгий формат ответа — только JSON:
  `{"categoryCode": "...", "priority": "LOW|MEDIUM|HIGH|CRITICAL", "sentiment": "POSITIVE|NEUTRAL|NEGATIVE", "summary": "до 300 символов", "confidence": 0.0-1.0}`.
  `temperature = 0.1`; `response_format: {"type":"json_object"}`, если модель поддерживает. `LlmResponseParser` извлекает первый JSON-объект из ответа, проверяет поля (неизвестная категория или приоритет → ошибка валидации). При невалидном ответе — 1 повтор запроса, затем `FAILED`.
- **Черновик ответа.** Вежливый ответ клиенту на русском от имени поддержки, с опорой только на переданные статьи и переписку; без выдуманных фактов; до 1200 символов; без подписи с именем.
- **Самообслуживание.** Ответ на вопрос только по переданным статьям; если статьи не покрывают вопрос — `suggestCreateTicket=true` и короткий ответ «рекомендуем создать обращение».
- **Human-in-the-loop:** ИИ никогда не публикует сообщения клиенту сам.
- Метрики: `ai_requests_total{type, status, provider}`, `ai_latency_seconds` (timer), `ai_tokens_total`.

---

## 10. Отчёты (SUPERVISOR, ADMIN)
Параметры: `from`, `to` (даты, по умолчанию последние 30 дней), `groupId` (опционально). Все считаются SQL-агрегацией на стороне БД (нативные запросы или JPQL с проекциями).

| Код | Отчёт | Показатели |
|---|---|---|
| R1 | Соблюдение SLA | По группам × приоритетам: всего решено, решено в срок, % в срок, нарушения первого ответа, среднее время первого ответа и решения (рабочие часы) |
| R2 | Эффективность агентов | По агентам: назначено, решено, активных сейчас, среднее время решения, % в SLA, средний CSAT, число переоткрытий |
| R3 | Категории и динамика | Распределение по категориям (кол-во, доля) + число созданных и решённых по дням |
| R4 | Эффективность ИИ | Всего классификаций; автоприменено; принято; изменено; отклонено; FAILED; доля автомаршрутизации; совпадение ИИ-категории с итоговой категорией (точность); средняя задержка; самообслуживание: всего, «помогло», доля предотвращённых обращений |

Отчёты используют SQL-функцию `business_minutes_between` с часовым поясом Europe/Minsk. Даты фильтра включительны, максимальная длина периода — 366 дней. Время решения учитывает накопленные минуты пауз. Ответ содержит `{code, title, from, to, groupId, columns, rows, totals, series}`. Элементы `columns` задают ключ, заголовок и тип значения.

Для R4 доля автоклассификации берётся по записям `AI_APPLIED` среди созданных обращений. Точность — совпадение предложенной и итоговой категории среди успешных классификаций. Показатели самообслуживания рассчитаны по всем группам, поскольку вопрос до создания тикета не привязан к группе.

Экспорт: `GET /api/v1/reports/{code}/export?format=csv&...` — CSV UTF-8 с BOM, разделитель `;`, русские заголовки, десятичная запятая и переводы строк CRLF.

---

## 11. REST API ticket-service (`/api/v1`, JSON)
Документация: springdoc-openapi, Swagger UI `/swagger-ui.html`, спецификация `/v3/api-docs` (экспортируется в `docs/api/openapi.json`).
Пагинация: `?page=0&size=20&sort=createdAt,desc` → `{content, page, size, totalElements, totalPages}`. `size` ≤ 100.
Ошибки — RFC 9457 Problem Details: `{type, title, status, detail, instance, code, errors:[{field, message}], traceId}`. Коды: 400 `VALIDATION_ERROR`, 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `NOT_FOUND`, 409 `ILLEGAL_TRANSITION` / `CONFLICT` / `OPTIMISTIC_LOCK`, 422 `BUSINESS_RULE_VIOLATION`, 429 `TOO_MANY_REQUESTS` (вход: 5 неудачных попыток за 15 мин на e-mail), 503 `AI_UNAVAILABLE` (ИИ) и `EXTERNAL_SERVICE_UNAVAILABLE` (прочие внешние сервисы, например isdayoff), 500 `INTERNAL_ERROR`.

| Метод и путь | Роли | Назначение |
|---|---|---|
| POST /auth/register | публично | регистрация клиента (FR-01) |
| POST /auth/login | публично | вход: `{accessToken, expiresIn, user}` + cookie `refresh_token` (HttpOnly, SameSite=Strict, Path=/api/v1/auth) |
| POST /auth/refresh | cookie | ротация (FR-03) |
| POST /auth/logout | публично (по refresh-cookie) | отзыв refresh-токена; **не требует access-токена**, иначе пользователь с истёкшим access не может выйти |
| GET /auth/me | auth | текущий пользователь |
| GET /categories | auth | активные категории |
| GET /support-groups | AGENT+ | группы (для эскалации) |
| GET /support-groups/{id}/members | SUPERVISOR, ADMIN | активные агенты группы (роль AGENT, status ACTIVE) для переназначения (UC-16) |
| POST /tickets | CLIENT | создать (FR-06); необязательный `assistantSuggestionId` принимает собственный ответ SELF_SERVICE и устанавливает канал `AI_ASSISTANT`. Чужой или отсутствующий ответ → 404 |
| GET /tickets | auth | список с фильтрами (`status` — несколько, `priority`, `categoryId`, `groupId`, `assigneeId`, `slaStatus`, `scope=mine\|group\|unassigned\|all`, `q`, `createdFrom`, `createdTo`); клиент всегда видит только свои |
| GET /tickets/{id} | автор, AGENT группы, SUPERVISOR, ADMIN | карточка (FR-09); INTERNAL-комментарии клиенту не отдаются |
| PATCH /tickets/{id}/classification | AGENT, SUPERVISOR | ручная смена категории и/или приоритета `{categoryId, priority, reason}` |
| POST /tickets/{id}/take | AGENT | взять (FR-14) |
| POST /tickets/{id}/assign | SUPERVISOR | `{assigneeId}` (FR-23) |
| POST /tickets/{id}/transitions | по таблице раздела 5 | `{action, comment, reason}` (FR-11, FR-15, FR-16) |
| POST /tickets/{id}/escalate | AGENT, SUPERVISOR | `{groupId, reason}` (FR-20) |
| GET /tickets/{id}/comments | доступ к карточке | переписка |
| POST /tickets/{id}/comments | автор, AGENT, SUPERVISOR | `{body, visibility, aiSuggestionId?}` (FR-10, FR-17); сотрудник может отправить `PENDING`-черновик того же обращения публичным комментарием с источником `AI_DRAFT` |
| GET /tickets/{id}/history | AGENT+ (клиенту — только смены статуса) | хронология |
| GET /tickets/{id}/ai-suggestions | AGENT, SUPERVISOR, ADMIN при доступе к обращению | ИИ-подсказки от новых к старым с названием предложенной категории |
| POST /tickets/{id}/ai/reply-draft | AGENT группы, SUPERVISOR | сгенерировать черновик для нефинального обращения по публичной переписке клиента и агента с учётом до трёх статей (FR-19) |
| POST /ai-suggestions/{id}/decision | AGENT, SUPERVISOR | `{decision: ACCEPT\|REJECT\|MODIFY, categoryId?, priority?, version?}` (FR-18); `version` — версия обращения |
| POST /tickets/{id}/feedback | CLIENT-автор | оценка (FR-12) |
| POST /assistant/ask | CLIENT | `{question}` от 10 до 2000 символов → `{suggestionId, answer, articles, suggestCreateTicket}` (FR-04). Если статьи не найдены, возвращается предложение создать обращение без обращения к LLM |
| POST /assistant/answers/{id}/feedback | CLIENT, автор вопроса | `{helpful}` (FR-05); повтор → 409, чужой ответ → 404 |
| GET /kb/articles, GET /kb/articles/{id} | auth (клиент — только PUBLISHED) | поиск `q`, `categoryId`, `status` |
| POST /kb/articles, PUT /kb/articles/{id} | AGENT, SUPERVISOR | черновик и редактирование |
| POST /kb/articles/{id}/publish, /archive | SUPERVISOR | публикация и архив |
| GET /notifications, GET /notifications/unread-count | auth | свои уведомления: `?page=&size=&unreadOnly=` → страница, новые сверху; счётчик → `{count}` |
| POST /notifications/{id}/read, POST /notifications/read-all | auth | отметка прочтения; чужое уведомление → 404; `read-all` → `{updated}` |
| GET /dashboard/sla | SUPERVISOR, ADMIN | FR-22 |
| GET /reports/{R1..R4}, GET /reports/{code}/export | SUPERVISOR, ADMIN | FR-24 |
| GET/POST/PATCH /admin/users, POST /admin/users/{id}/block, /unblock | ADMIN | FR-25 |
| CRUD /admin/support-groups, PUT/DELETE /admin/support-groups/{id}/members/{userId} | ADMIN | FR-26 |
| CRUD /admin/categories, PUT /admin/categories/{id}/keywords | ADMIN | FR-26 |
| GET /admin/sla-policies, PUT /admin/sla-policies/{id} | ADMIN | FR-26 |
| GET /admin/calendar?year=, POST /admin/calendar/sync?year=, PUT /admin/calendar/{date} | ADMIN | FR-27 |
| GET /admin/settings, PUT /admin/settings/{key} | ADMIN | FR-28 |
| GET /actuator/health, /actuator/prometheus, /actuator/info | health — публично, остальное — внутренняя сеть | мониторинг |

Решения по подсказке CLASSIFICATION:

| Статус | `ACCEPT` | `MODIFY` | `REJECT` |
|---|---|---|---|
| `PENDING` | применить предложенную классификацию → `ACCEPTED` | применить переданные значения → `MODIFIED` | сохранить решение → `REJECTED` |
| `APPLIED` | подтвердить текущие значения → `ACCEPTED` | применить переданные значения → `MODIFIED` | сохранить решение без отката классификации → `REJECTED` |

При изменении классификации применяются общие правила пересчёта SLA и маршрутизации. Для `PENDING`-черновика кнопка «Отбросить» отправляет `REJECT`. При отправке публичного комментария подсказка получает `ACCEPTED`, если текст совпал с черновиком после удаления крайних пробелов и нормализации переводов строк, или `MODIFIED`, если сотрудник его изменил. Повторное решение по подсказке возвращает 409.

Удаление обращений через API не предусмотрено (только отмена), что сохраняет аудит.

---

## 12. Безопасность
- Spring Security, stateless; access JWT (HS256, секрет ≥ 256 бит из env `JWT_SECRET`, TTL 15 мин, claims: `sub`=userId, `email`, `role`); refresh — случайные 256 бит (Base64Url), в БД только SHA-256, TTL 7 дней, ротация при каждом обновлении, повторное использование → отзыв всего семейства.
- Ротация refresh-токена атомарна: токен помечается использованным условным `UPDATE … WHERE revoked_at IS NULL`; если затронуто 0 строк (параллельный запрос уже использовал токен), это повторное использование → отзыв семейства и 401. Два одновременных `/auth/refresh` с одним токеном не могут оба получить новые токены.
- При входе несуществующего e-mail и неверного пароля время ответа не должно различаться (для несуществующего пользователя выполняется сравнение BCrypt с фиктивным хешем).
- BCrypt (strength 10). Блокировка пользователя → отзыв refresh-токенов; при проверке JWT пользователь со статусом BLOCKED отклоняется.
- RBAC: `@PreAuthorize` на сервисах и контроллерах + проверки владения (клиент — только свои обращения; агент — только обращения своих групп).
- Валидация Jakarta Bean Validation на DTO + доменные инварианты; глобальный `@RestControllerAdvice` → Problem Details; стек-трейсы наружу не отдаются.
- Ограничение попыток входа (in-memory счётчик, 5 за 15 мин).
- CORS — только origin фронтенда (в dev); в prod единый origin через nginx. Заголовки безопасности (CSP, X-Content-Type-Options, X-Frame-Options) — в nginx.
- Секреты только в `.env` (в репозитории — `.env.example`). Пароли и токены не логируются; ПДн маскируются перед отправкой в LLM.
- Межсервисный ключ `X-Internal-Api-Key`; ai-assistant-service не публикуется наружу в prod-compose.
- HTTPS — на reverse proxy в продуктивной среде (описывается в ПЗ; локально HTTP).
- Резервное копирование: скрипт `scripts/backup.sh` (pg_dump в `backups/`) и `scripts/restore.sh`.

---

## 13. Логирование и мониторинг
- Структурированные JSON-логи (встроенный structured logging Spring Boot, формат ECS) в обоих сервисах; поля: `traceId`, `spanId`, `ticketNumber` (MDC, где применимо).
- Бизнес-логи уровня INFO: создание, назначение, смена статуса, эскалация, нарушение SLA, применение ИИ; интеграции: запрос и ответ (без тела с ПДн), длительность, статус; Kafka: отправка, получение, повтор, DLT — WARN/ERROR.
- Micrometer Tracing: `traceId` сквозной через HTTP (RestClient) и Kafka.
- Actuator: `health` (db, kafka — собственный `KafkaHealthIndicator` через AdminClient с таймаутом 3 с; `aiAssistant` — проверка доступности ai-assistant-service; liveness и readiness), `prometheus`, `info`. Группа readiness включает только `db` и `kafka`: недоступность ИИ-сервиса не делает ticket-service неготовым (NFR-04). Healthcheck контейнера использует `/actuator/health/readiness`.
- Метрики приложения: `tickets_created_total`, `tickets_routed_total{method}`, `ticket_transitions_total{action}`, `sla_breaches_total`, `outbox_pending` (gauge), `kafka_dlt_messages_total{topic}`, `ai_requests_total{type,status,provider}`, `ai_latency_seconds{type}`, `ai_tokens_total{kind}`.
- Grafana: provisioned дашборд «TicketFlow» (6–8 панелей).

---

## 14. Нефункциональные требования (ISO/IEC 25010:2023)
| ID | Характеристика | Требование | Проверка |
|---|---|---|---|
| NFR-01 | Производительность | p95 времени ответа API чтения ≤ 500 мс при 50 одновременных пользователях на демо-данных; список обращений — только с пагинацией | нагрузочный прогон (k6 или JMeter, опционально), метрики |
| NFR-02 | Производительность | ИИ-классификация применяется ≤ 30 с после создания в 95 % случаев при доступном LLM | метрика `ai_latency_seconds` |
| NFR-03 | Надёжность | События не теряются при недоступности Kafka (outbox); повторная доставка и DLT; данные сохраняются между перезапусками (volume) | интеграционный тест, демонстрация |
| NFR-04 | Надёжность | Отказ LLM или isdayoff не блокирует создание и обработку обращений | тест с отключённым WireMock |
| NFR-05 | Безопасность | Раздел 12 | тесты безопасности, ревью |
| NFR-06 | Удобство использования | Интерфейс на русском; адаптивность от 768 px; ключевые действия не дальше 3 кликов; сообщения об ошибках рядом с полями | сценарное тестирование |
| NFR-07 | Сопровождаемость | Слоистая модульная структура; покрытие тестами доменного и прикладного слоёв ≥ 60 % (JaCoCo); OpenAPI-контракт | отчёт JaCoCo |
| NFR-08 | Совместимость | Последние версии Chrome, Firefox, Edge, Safari; любой OpenAI-совместимый LLM-провайдер | ручная проверка |
| NFR-09 | Переносимость | Запуск `docker compose up` на macOS, Linux, Windows (amd64 и arm64) без IDE | развёртывание по инструкции |
| NFR-10 | Безопасность функционирования | ИИ работает в режиме human-in-the-loop; автоприменение только классификации выше порога | ревью |

---

## 15. Пользовательский интерфейс
Ant Design; светлая тема; основной цвет `#1F6FEB`; шрифт системный. Левое меню зависит от роли; в шапке — колокольчик уведомлений (опрос раз в 30 с) и профиль.
| Роль | Экраны |
|---|---|
| Гость | Вход, регистрация |
| Клиент | «Мои обращения» (таблица + фильтры); «Новое обращение» (панель ИИ-ассистента: «Спросите ассистента» → ответ + статьи + «Помогло / Создать обращение»); карточка обращения (переписка, шкала статусов, сроки, подтвердить или переоткрыть, оценка); база знаний |
| Агент | Очередь (вкладки «Мои / Группа / Неназначенные», цвет SLA: зелёный, жёлтый, красный, таймер до срока); карточка обращения (реквизиты, действия по статусу, переписка с внутренними заметками, **ИИ-панель**: резюме, тональность, предложенная категория и приоритет с уверенностью, «Принять / Отклонить / Изменить», «Сгенерировать ответ» → редактируемый черновик → «Отправить»); эскалация (модальное окно); база знаний (черновики) |
| Руководитель | Дашборд SLA (плитки, список «под угрозой / нарушено», диаграмма нагрузки агентов); все обращения с переназначением; отчёты R1–R4 (таблица + график + CSV); модерация БЗ |
| Администратор | Пользователи; группы и состав; категории и ключевые слова; SLA-политики; производственный календарь (сетка года + «Синхронизировать»); настройки |

Карточка свежего `NEW`-обращения без исполнителя опрашивается раз в 3 с до назначения или достижения двухминутного возраста. ИИ-панель запрашивает классификацию с тем же интервалом до получения результата или завершения двухминутного окна. В скрытой вкладке опрос счётчика уведомлений приостанавливается.

Валидация форм — React Hook Form + Zod; правила совпадают с backend.

---

## 16. Тестирование
| Уровень | Что | Инструменты |
|---|---|---|
| Модульные | `SlaCalculator` (все примеры алгоритма 2), `TicketStateMachine` (каждый разрешённый и запрещённый переход, роли), `RoutingService` (ИИ выше и ниже порога, правила, наименее загруженный, перегрузка), `RuleBasedClassifier`, `PiiMasker`, `LlmResponseParser`, `SlaMonitor`, `JwtService`, `RefreshTokenService` (ротация, повторное использование) | JUnit 5, Mockito, AssertJ |
| Интеграционные | Repository и отчётные запросы на реальной PostgreSQL; auth-поток через MockMvc или RestTestClient; создание обращения → outbox → Kafka → (тестовый продюсер `AiAnalysisCompleted`) → маршрутизация применена; «ядовитое» сообщение → DLT; isdayoff-клиент через WireMock (включая ошибки 101/199 и таймаут); ai-assistant-service: Kafka → WireMock OpenRouter → Kafka; RBAC (403/404 на чужие обращения) | Testcontainers (PostgreSQL 17, Kafka), WireMock, Awaitility |
| Frontend | Валидация форм, отображение ИИ-панели, защищённые маршруты | Vitest, React Testing Library |
| Функциональные | Таблица тест-кейсов по всем UC (для ПЗ 4.1); опционально Playwright smoke: вход → создание → обработка агентом → закрытие | ручное, Playwright |
| Покрытие | ≥ 60 % строк в пакетах `domain` и `application` | JaCoCo (отчёт в `target/site/jacoco`) |

---

## 17. Развёртывание
- `docker-compose.yml` в корне: `postgres`, `kafka`, `kafka-ui`, `ticket-service`, `ai-assistant-service`, `frontend` (nginx); профиль `monitoring`: `prometheus`, `grafana`. Healthchecks и `depends_on: condition: service_healthy`. Volume для данных PostgreSQL.
- Многоступенчатые Dockerfile (Maven build → JRE 21 slim; Node build → nginx-alpine), образы multi-arch.
- `.env.example`: `POSTGRES_*`, `JWT_SECRET`, `INTERNAL_API_KEY`, `AI_PROVIDER`, `LLM_BASE_URL`, `LLM_API_KEY`, `LLM_MODEL`, `TELEGRAM_BOT_TOKEN`, `SPRING_PROFILES_ACTIVE=demo`.
- Порты (host): frontend 8080, ticket-service 8081 (Swagger), ai-assistant-service 8082 (только dev), Kafka UI 8090, Prometheus 9090, Grafana 3000, PostgreSQL 5432.
- CI: GitHub Actions — сборка и тесты backend (`mvn -B verify`), сборка, линтер и тесты frontend.

---

## 18. Трассировка требований заданий (для ревью и ПЗ)
| Пункт задания | Где реализовано |
|---|---|
| А 3.1 Веб-приложение, backend + SPA, обоснованная архитектура | раздел 7; ПЗ 3.1 |
| А 3.1.1 Отделение бизнес-логики, DI, SOLID/DRY/KISS/YAGNI | слои `api/application/domain/infrastructure`, constructor injection |
| А 3.1.2 SPA: компоненты, маршрутизация, состояние, формы и валидация | раздел 15 |
| А 3.1.3 Прямое взаимодействие + Kafka + ≥2 внешних API | 7.3; 7.4; OpenRouter, isdayoff (+ Telegram) |
| А 3.1.4 PostgreSQL 15+, ≥8 таблиц, 3НФ, миграции | раздел 6: PostgreSQL 17, 18 таблиц, Flyway |
| А 3.1.5 Логи, health checks, метрики | раздел 13 |
| А 3.2.1 ≥16 use case | раздел 3: 24 |
| А 3.2.2 Списки, CRUD, пагинация, фильтры, сортировка, агрегация, контракты | раздел 11, раздел 10 |
| А 3.2.3 Регистрация, аутентификация, роли | FR-01…03, раздел 2 |
| А 3.3.1 Ошибки, таймауты, ограниченные повторы, Kafka retry, кэш, индексы | 7.3, 7.4, 6.1; кэш — Spring Cache (Caffeine) для категорий, SLA-политик, календаря и настроек |
| А 3.3.2 JWT, refresh, RBAC, BCrypt | раздел 12 |
| А 3.4.1 Функциональные, модульные, Testcontainers, проверка Kafka | раздел 16 |
| А 3.4.2 Docker, Compose, CI/CD | раздел 17 |
| Б 3.4.2 ≥15 ФТ, ≥9 не CRUD | 32 ФТ, 18 не CRUD |
| Б 3.4.3 ≥3 роли, поиск, фильтры, сортировка, ≥3 бизнес-операции, отчёты, валидация | раздел 2, 11, 8, 10 |
| Б 3.4.5–3.4.8 ≥10 таблиц, ключи, ограничения, ≥5 запросов со связанными данными, 3НФ, атомарность | раздел 6 (6.5 — запросы), транзакции в сервисах |
| Б 3.5 ≥2 взаимодействующих компонента, описан интеграционный сценарий | 7.1, 7.5 |
| Б 4.3.7 Три алгоритма | раздел 8 |
| Б 3.6.3 Запуск без среды разработки | раздел 17 |


---

## История изменений

**1.1 (30.10.2026, по итогам ревью этапа 1).**
1. §8 алгоритм 2: правило паузы SLA переписано. Формулировка 1.0 («ещё не наступившие сроки сдвигаются») при буквальном чтении относительно момента возобновления не сдвигала срок, попавший внутрь окна паузы, и обращение сразу становилось просроченным. Новое правило — пересчёт от `created_at` с накопленными минутами пауз; добавлена колонка `tickets.sla_paused_minutes` (миграция V3).
2. §5: `ASSIGN` разрешён также из `IN_PROGRESS` и `WAITING_CUSTOMER` (статус не меняется) — без этого UC-16 «Перераспределить обращения» не работал бы для обращений в работе.
3. §6.1: `refresh_tokens.token_hash` — `VARCHAR(64)` (принятое отклонение этапа 1).
4. §11: код ошибки `EXTERNAL_SERVICE_UNAVAILABLE` (принятое отклонение этапа 1); `POST /auth/logout` не требует access-токена.
5. §12: атомарная ротация refresh-токена; выравнивание времени ответа при входе.
6. Принято как есть из этапа 1: `ASSIGN` и `ESCALATE` выполняются только выделенными эндпоинтами `/assign` и `/escalate`; на `/transitions` они возвращают 422. Порт PostgreSQL на хосте задаётся `POSTGRES_PORT`.

**1.2 (30.10.2026, этап 2).**
1. §11: `GET /support-groups/{id}/members` для SUPERVISOR и ADMIN — только активные агенты группы. Админский список состава остаётся на `GET /admin/support-groups/{id}/members`.

**1.3 (15.11.2026, этап 3).**
1. §6.1, табл. 17: колонка `outbox_events.next_attempt_at` и индекс `(status, next_attempt_at)` (миграция V4); §7.4: формула задержки публикатора.
2. §7.4: состав полей событий `ticket.events`; в события не входят тема и тексты.
3. §7.6 (новый): таблица получателей уведомлений.
4. §8, алгоритм 1: при нулевой оценке правил берётся категория-подсказка клиента; позднее применение результата ИИ; поведение резервной джобы; повторная маршрутизация при эскалации и при смене классификации.
5. §11: параметры и ответы эндпоинтов уведомлений.
6. §13: группа readiness (db и kafka), метки метрик; индикатор `aiAssistant` перенесён на этап 3b.

**1.4 (30.11.2026, этап 3b).**
1. §6 и §11: поиск опубликованных статей, самообслуживание, `assistantSuggestionId`, переходы оценки ответа и матрица решений по подсказкам.
2. §11: связь черновика с публичным комментарием, источник `AI_DRAFT` и финальные статусы черновика.
3. §13 и §15: индикатор ИИ-сервиса, опрос карточки, ИИ-панель и уведомления в шапке.


**1.5 (30.11.2026, этап 4).** Автоматические проверки SLA, обработка просрочки без пересчёта сроков, автозакрытие по рабочим дням, Telegram и роли в базе знаний. `TELEGRAM_API_URL` задаёт адрес Bot API, `APP_PUBLIC_URL` используется в ссылках на обращения.

**1.6 (30.11.2026, этап 4b).** Дашборд SLA, типы колонок и расчёты отчётов R1–R4, SQL-функция рабочих минут, CSV.
