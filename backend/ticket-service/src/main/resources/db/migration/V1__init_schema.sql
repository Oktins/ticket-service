-- TicketFlow: полная схема (18 таблиц). Перечисления — VARCHAR + CHECK.
-- Время — TIMESTAMPTZ, календарные даты — DATE.

CREATE SEQUENCE ticket_number_seq AS BIGINT START WITH 1 INCREMENT BY 1;

-- 1. roles
CREATE TABLE roles (
    id          SMALLSERIAL PRIMARY KEY,
    code        VARCHAR(20)  NOT NULL UNIQUE,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    CONSTRAINT ck_roles_code CHECK (code IN ('CLIENT', 'AGENT', 'SUPERVISOR', 'ADMIN'))
);

-- 2. users
CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    phone         VARCHAR(30),
    role_id       SMALLINT     NOT NULL REFERENCES roles (id),
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    last_login_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'BLOCKED')),
    CONSTRAINT ck_users_full_name CHECK (char_length(full_name) BETWEEN 2 AND 150)
);

CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));

-- 3. refresh_tokens
CREATE TABLE refresh_tokens (
    id             BIGSERIAL PRIMARY KEY,
    user_id        BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash     VARCHAR(64) NOT NULL UNIQUE,
    family_id      UUID        NOT NULL,
    expires_at     TIMESTAMPTZ NOT NULL,
    revoked_at     TIMESTAMPTZ,
    replaced_by_id BIGINT      REFERENCES refresh_tokens (id),
    user_agent     VARCHAR(255),
    ip_address     VARCHAR(45),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens (family_id);

-- 4. support_groups
CREATE TABLE support_groups (
    id               BIGSERIAL PRIMARY KEY,
    name             VARCHAR(100) NOT NULL UNIQUE,
    description      VARCHAR(500),
    telegram_chat_id VARCHAR(50),
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 5. group_members
CREATE TABLE group_members (
    group_id  BIGINT      NOT NULL REFERENCES support_groups (id) ON DELETE CASCADE,
    user_id   BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (group_id, user_id)
);

CREATE INDEX ix_group_members_user ON group_members (user_id);

-- 6. categories
CREATE TABLE categories (
    id               BIGSERIAL PRIMARY KEY,
    code             VARCHAR(50)  NOT NULL UNIQUE,
    name             VARCHAR(100) NOT NULL UNIQUE,
    description      VARCHAR(500),
    default_group_id BIGINT       NOT NULL REFERENCES support_groups (id),
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE
);

-- 7. category_keywords
CREATE TABLE category_keywords (
    id          BIGSERIAL PRIMARY KEY,
    category_id BIGINT       NOT NULL REFERENCES categories (id) ON DELETE CASCADE,
    keyword     VARCHAR(100) NOT NULL,
    weight      SMALLINT     NOT NULL DEFAULT 1,
    CONSTRAINT uq_category_keywords UNIQUE (category_id, keyword),
    CONSTRAINT ck_category_keywords_weight CHECK (weight BETWEEN 1 AND 5)
);

-- 8. sla_policies
CREATE TABLE sla_policies (
    id                      BIGSERIAL PRIMARY KEY,
    priority                VARCHAR(10)  NOT NULL UNIQUE,
    name                    VARCHAR(100) NOT NULL,
    first_response_minutes  INT          NOT NULL,
    resolution_minutes      INT          NOT NULL,
    is_active               BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_sla_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_sla_first_response CHECK (first_response_minutes > 0),
    CONSTRAINT ck_sla_resolution CHECK (resolution_minutes > first_response_minutes)
);

-- 9. business_calendar
CREATE TABLE business_calendar (
    calendar_date DATE         PRIMARY KEY,
    day_type      VARCHAR(12)  NOT NULL,
    source        VARCHAR(10)  NOT NULL,
    synced_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_calendar_day_type CHECK (day_type IN ('WORKING', 'NON_WORKING', 'SHORTENED')),
    CONSTRAINT ck_calendar_source CHECK (source IN ('ISDAYOFF', 'DEFAULT', 'MANUAL'))
);

-- 10. tickets
CREATE TABLE tickets (
    id                      BIGSERIAL PRIMARY KEY,
    number                  VARCHAR(20)  NOT NULL UNIQUE,
    subject                 VARCHAR(200) NOT NULL,
    description             TEXT         NOT NULL,
    status                  VARCHAR(20)  NOT NULL,
    priority                VARCHAR(10)  NOT NULL DEFAULT 'MEDIUM',
    channel                 VARCHAR(20)  NOT NULL DEFAULT 'PORTAL',
    client_id               BIGINT       NOT NULL REFERENCES users (id),
    category_id             BIGINT       REFERENCES categories (id),
    group_id                BIGINT       REFERENCES support_groups (id),
    assignee_id             BIGINT       REFERENCES users (id),
    sla_policy_id           BIGINT       REFERENCES sla_policies (id),
    first_response_due_at   TIMESTAMPTZ,
    resolution_warning_at   TIMESTAMPTZ,
    resolution_due_at       TIMESTAMPTZ,
    first_responded_at      TIMESTAMPTZ,
    first_response_breached BOOLEAN      NOT NULL DEFAULT FALSE,
    sla_status              VARCHAR(10)  NOT NULL DEFAULT 'ON_TRACK',
    sla_paused_at           TIMESTAMPTZ,
    escalation_level        SMALLINT     NOT NULL DEFAULT 0,
    reopen_count            SMALLINT     NOT NULL DEFAULT 0,
    assigned_at             TIMESTAMPTZ,
    resolved_at             TIMESTAMPTZ,
    closed_at               TIMESTAMPTZ,
    version                 BIGINT       NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_tickets_status CHECK (status IN (
        'NEW', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CUSTOMER', 'RESOLVED', 'CLOSED', 'CANCELLED')),
    CONSTRAINT ck_tickets_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_tickets_channel CHECK (channel IN ('PORTAL', 'AI_ASSISTANT')),
    CONSTRAINT ck_tickets_sla_status CHECK (sla_status IN ('ON_TRACK', 'AT_RISK', 'BREACHED', 'MET')),
    CONSTRAINT ck_tickets_escalation CHECK (escalation_level >= 0),
    CONSTRAINT ck_tickets_reopen CHECK (reopen_count >= 0),
    CONSTRAINT ck_tickets_subject CHECK (char_length(subject) BETWEEN 5 AND 200),
    CONSTRAINT ck_tickets_description CHECK (char_length(description) BETWEEN 10 AND 5000),
    CONSTRAINT ck_tickets_resolved_at CHECK (resolved_at IS NULL OR resolved_at >= created_at),
    CONSTRAINT ck_tickets_closed_at CHECK (closed_at IS NULL OR closed_at >= created_at)
);

CREATE INDEX ix_tickets_client_created ON tickets (client_id, created_at DESC);
CREATE INDEX ix_tickets_group_status ON tickets (group_id, status);
CREATE INDEX ix_tickets_assignee_status ON tickets (assignee_id, status);
CREATE INDEX ix_tickets_status_due ON tickets (status, resolution_due_at);
CREATE INDEX ix_tickets_category ON tickets (category_id);
CREATE INDEX ix_tickets_created ON tickets (created_at);
CREATE INDEX ix_tickets_resolution_due_open ON tickets (resolution_due_at)
    WHERE status IN ('NEW', 'ASSIGNED', 'IN_PROGRESS');

-- 13. ai_suggestions (до комментариев: на них ссылается ticket_comments)
CREATE TABLE ai_suggestions (
    id                     BIGSERIAL PRIMARY KEY,
    ticket_id              BIGINT REFERENCES tickets (id) ON DELETE CASCADE,
    requested_by           BIGINT REFERENCES users (id),
    type                   VARCHAR(20)  NOT NULL,
    status                 VARCHAR(15)  NOT NULL,
    question               TEXT,
    suggested_category_id  BIGINT REFERENCES categories (id),
    suggested_priority     VARCHAR(10),
    sentiment              VARCHAR(10),
    summary                TEXT,
    generated_text         TEXT,
    confidence             NUMERIC(4, 3),
    helpful                BOOLEAN,
    provider               VARCHAR(30),
    model                  VARCHAR(100),
    latency_ms             INT,
    prompt_tokens          INT,
    completion_tokens      INT,
    error_message          VARCHAR(1000),
    source_event_id        UUID UNIQUE,
    decided_by             BIGINT REFERENCES users (id),
    decided_at             TIMESTAMPTZ,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ai_type CHECK (type IN ('CLASSIFICATION', 'REPLY_DRAFT', 'SELF_SERVICE')),
    CONSTRAINT ck_ai_status CHECK (status IN ('PENDING', 'APPLIED', 'ACCEPTED', 'MODIFIED', 'REJECTED', 'FAILED')),
    CONSTRAINT ck_ai_priority CHECK (suggested_priority IS NULL OR suggested_priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_ai_sentiment CHECK (sentiment IS NULL OR sentiment IN ('POSITIVE', 'NEUTRAL', 'NEGATIVE')),
    CONSTRAINT ck_ai_confidence CHECK (confidence IS NULL OR (confidence >= 0 AND confidence <= 1)),
    CONSTRAINT ck_ai_self_service CHECK ((type = 'SELF_SERVICE') = (ticket_id IS NULL))
);

CREATE INDEX ix_ai_suggestions_ticket ON ai_suggestions (ticket_id, type, created_at DESC);

-- 11. ticket_comments
CREATE TABLE ticket_comments (
    id               BIGSERIAL PRIMARY KEY,
    ticket_id        BIGINT       NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    author_id        BIGINT REFERENCES users (id),
    body             TEXT         NOT NULL,
    visibility       VARCHAR(10)  NOT NULL,
    source           VARCHAR(10)  NOT NULL DEFAULT 'MANUAL',
    ai_suggestion_id BIGINT REFERENCES ai_suggestions (id),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_comments_body CHECK (char_length(body) BETWEEN 1 AND 10000),
    CONSTRAINT ck_comments_visibility CHECK (visibility IN ('PUBLIC', 'INTERNAL')),
    CONSTRAINT ck_comments_source CHECK (source IN ('MANUAL', 'AI_DRAFT', 'SYSTEM'))
);

CREATE INDEX ix_ticket_comments_ticket ON ticket_comments (ticket_id, created_at);

-- 12. ticket_history
CREATE TABLE ticket_history (
    id         BIGSERIAL PRIMARY KEY,
    ticket_id  BIGINT       NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    event_type VARCHAR(30)  NOT NULL,
    old_value  VARCHAR(100),
    new_value  VARCHAR(100),
    actor_id   BIGINT REFERENCES users (id),
    comment    VARCHAR(1000),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_history_event CHECK (event_type IN (
        'CREATED', 'STATUS_CHANGED', 'ASSIGNED', 'PRIORITY_CHANGED', 'CATEGORY_CHANGED',
        'ESCALATED', 'SLA_WARNING', 'SLA_BREACHED', 'AI_APPLIED', 'REOPENED'))
);

CREATE INDEX ix_ticket_history_ticket ON ticket_history (ticket_id, created_at);

-- 14. knowledge_articles
CREATE TABLE knowledge_articles (
    id            BIGSERIAL PRIMARY KEY,
    title         VARCHAR(200) NOT NULL,
    content       TEXT         NOT NULL,
    category_id   BIGINT REFERENCES categories (id),
    status        VARCHAR(10)  NOT NULL DEFAULT 'DRAFT',
    author_id     BIGINT       NOT NULL REFERENCES users (id),
    published_at  TIMESTAMPTZ,
    search_vector TSVECTOR GENERATED ALWAYS AS (
        setweight(to_tsvector('russian', coalesce(title, '')), 'A') ||
        setweight(to_tsvector('russian', coalesce(content, '')), 'B')
    ) STORED,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_articles_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'))
);

CREATE INDEX ix_knowledge_articles_search ON knowledge_articles USING GIN (search_vector);

-- 15. notifications
CREATE TABLE notifications (
    id              BIGSERIAL PRIMARY KEY,
    recipient_id    BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    ticket_id       BIGINT REFERENCES tickets (id) ON DELETE CASCADE,
    type            VARCHAR(30)  NOT NULL,
    title           VARCHAR(200) NOT NULL,
    message         VARCHAR(1000) NOT NULL,
    is_read         BOOLEAN      NOT NULL DEFAULT FALSE,
    source_event_id UUID,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    read_at         TIMESTAMPTZ,
    CONSTRAINT uq_notifications_event UNIQUE (source_event_id, recipient_id),
    CONSTRAINT ck_notifications_type CHECK (type IN (
        'TICKET_CREATED', 'TICKET_ASSIGNED', 'STATUS_CHANGED', 'NEW_COMMENT',
        'SLA_WARNING', 'SLA_BREACHED', 'TICKET_ESCALATED'))
);

CREATE INDEX ix_notifications_recipient ON notifications (recipient_id, is_read, created_at DESC);

-- 16. ticket_feedback
CREATE TABLE ticket_feedback (
    id         BIGSERIAL PRIMARY KEY,
    ticket_id  BIGINT      NOT NULL UNIQUE REFERENCES tickets (id) ON DELETE CASCADE,
    rating     SMALLINT    NOT NULL,
    comment    VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_feedback_rating CHECK (rating BETWEEN 1 AND 5)
);

-- 17. outbox_events
CREATE TABLE outbox_events (
    id             UUID PRIMARY KEY,
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   BIGINT       NOT NULL,
    event_type     VARCHAR(50)  NOT NULL,
    topic          VARCHAR(100) NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(10)  NOT NULL DEFAULT 'NEW',
    attempts       INT          NOT NULL DEFAULT 0,
    last_error     VARCHAR(1000),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ,
    CONSTRAINT ck_outbox_status CHECK (status IN ('NEW', 'PUBLISHED', 'FAILED'))
);

CREATE INDEX ix_outbox_status_created ON outbox_events (status, created_at);

-- 18. system_settings
CREATE TABLE system_settings (
    setting_key   VARCHAR(100) PRIMARY KEY,
    setting_value VARCHAR(500) NOT NULL,
    value_type    VARCHAR(10)  NOT NULL,
    description   VARCHAR(255),
    updated_by    BIGINT REFERENCES users (id),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_settings_type CHECK (value_type IN ('BOOLEAN', 'INTEGER', 'DECIMAL', 'STRING'))
);

COMMENT ON TABLE roles IS 'Справочник ролей пользователей TicketFlow';
COMMENT ON COLUMN roles.code IS 'Код роли: CLIENT, AGENT, SUPERVISOR или ADMIN';
COMMENT ON COLUMN roles.name IS 'Отображаемое название роли';

COMMENT ON TABLE users IS 'Учётные записи клиентов и сотрудников';
COMMENT ON COLUMN users.email IS 'Адрес электронной почты; уникальность без учёта регистра';
COMMENT ON COLUMN users.password_hash IS 'Хеш пароля BCrypt, сам пароль не хранится';
COMMENT ON COLUMN users.full_name IS 'Фамилия, имя и отчество';
COMMENT ON COLUMN users.role_id IS 'Единственная роль пользователя';
COMMENT ON COLUMN users.status IS 'ACTIVE — может войти, BLOCKED — вход и JWT запрещены';
COMMENT ON COLUMN users.last_login_at IS 'Момент последнего успешного входа';

COMMENT ON TABLE refresh_tokens IS 'Refresh-токены: в базе только хеш SHA-256, семейство для ротации';
COMMENT ON COLUMN refresh_tokens.token_hash IS 'SHA-256 токена в hex (64 символа); сам токен не хранится';
COMMENT ON COLUMN refresh_tokens.family_id IS 'Семейство ротации: повторное использование отзывает всё семейство';
COMMENT ON COLUMN refresh_tokens.revoked_at IS 'Момент отзыва; непустое значение означает, что токен использован или отозван';
COMMENT ON COLUMN refresh_tokens.replaced_by_id IS 'Следующий токен того же семейства после ротации';

COMMENT ON TABLE support_groups IS 'Группы поддержки, на которые маршрутизируются обращения';
COMMENT ON COLUMN support_groups.name IS 'Уникальное название группы';
COMMENT ON COLUMN support_groups.telegram_chat_id IS 'Идентификатор Telegram-чата для уведомлений группы';
COMMENT ON COLUMN support_groups.is_active IS 'Неактивная группа не предлагается для новых назначений';

COMMENT ON TABLE group_members IS 'Состав групп: агенты и руководители могут входить в несколько групп';
COMMENT ON COLUMN group_members.joined_at IS 'Момент включения пользователя в группу';

COMMENT ON TABLE categories IS 'Категории обращений и группа по умолчанию';
COMMENT ON COLUMN categories.code IS 'Латинский код категории, например NETWORK';
COMMENT ON COLUMN categories.description IS 'Описание для промпта ИИ-классификации';
COMMENT ON COLUMN categories.default_group_id IS 'Группа, в которую попадает обращение этой категории';
COMMENT ON COLUMN categories.is_active IS 'Неактивная категория скрыта от клиентов';

COMMENT ON TABLE category_keywords IS 'Основы слов и веса для классификации обращения по правилам';
COMMENT ON COLUMN category_keywords.keyword IS 'Основа слова в нижнем регистре';
COMMENT ON COLUMN category_keywords.weight IS 'Вес совпадения от 1 до 5';

COMMENT ON TABLE sla_policies IS 'Нормативы первого ответа и решения в рабочих минутах';
COMMENT ON COLUMN sla_policies.priority IS 'Приоритет, для которого действует политика';
COMMENT ON COLUMN sla_policies.first_response_minutes IS 'Срок первого ответа в рабочих минутах';
COMMENT ON COLUMN sla_policies.resolution_minutes IS 'Срок решения в рабочих минутах, больше срока первого ответа';

COMMENT ON TABLE business_calendar IS 'Производственный календарь Республики Беларусь';
COMMENT ON COLUMN business_calendar.calendar_date IS 'Календарная дата';
COMMENT ON COLUMN business_calendar.day_type IS 'WORKING, NON_WORKING или SHORTENED';
COMMENT ON COLUMN business_calendar.source IS 'ISDAYOFF — внешний API, DEFAULT — правило выходных, MANUAL — ручная правка';

COMMENT ON TABLE tickets IS 'Обращения клиентов';
COMMENT ON COLUMN tickets.number IS 'Публичный номер вида TF-000123 из последовательности ticket_number_seq';
COMMENT ON COLUMN tickets.status IS 'Статус конечного автомата жизненного цикла';
COMMENT ON COLUMN tickets.priority IS 'Приоритет LOW, MEDIUM, HIGH или CRITICAL';
COMMENT ON COLUMN tickets.channel IS 'Канал создания: портал или ИИ-ассистент';
COMMENT ON COLUMN tickets.client_id IS 'Автор обращения';
COMMENT ON COLUMN tickets.assignee_id IS 'Текущий исполнитель';
COMMENT ON COLUMN tickets.first_response_due_at IS 'Крайний срок первого ответа';
COMMENT ON COLUMN tickets.resolution_warning_at IS 'Момент 80% срока решения';
COMMENT ON COLUMN tickets.resolution_due_at IS 'Крайний срок решения';
COMMENT ON COLUMN tickets.first_responded_at IS 'Фактическое время первого публичного ответа сотрудника';
COMMENT ON COLUMN tickets.sla_status IS 'Состояние SLA: в срок, под угрозой, нарушено или соблюдено';
COMMENT ON COLUMN tickets.sla_paused_at IS 'Начало паузы SLA, пока обращение ждёт клиента';
COMMENT ON COLUMN tickets.escalation_level IS 'Сколько раз обращение эскалировали';
COMMENT ON COLUMN tickets.reopen_count IS 'Сколько раз клиент переоткрывал обращение';
COMMENT ON COLUMN tickets.version IS 'Версия оптимистической блокировки';

COMMENT ON TABLE ticket_comments IS 'Переписка по обращению, публичная и внутренняя';
COMMENT ON COLUMN ticket_comments.visibility IS 'PUBLIC виден клиенту, INTERNAL — только сотрудникам';
COMMENT ON COLUMN ticket_comments.source IS 'MANUAL, черновик ИИ или системное сообщение';
COMMENT ON COLUMN ticket_comments.author_id IS 'Автор; пусто для системного сообщения';

COMMENT ON TABLE ticket_history IS 'Журнал событий обращения для аудита';
COMMENT ON COLUMN ticket_history.event_type IS 'Тип события: создание, смена статуса, назначение, эскалация и др.';
COMMENT ON COLUMN ticket_history.actor_id IS 'Кто выполнил действие; пусто, если это система';

COMMENT ON TABLE ai_suggestions IS 'Результаты ИИ: классификация, черновик ответа, самообслуживание';
COMMENT ON COLUMN ai_suggestions.type IS 'CLASSIFICATION, REPLY_DRAFT или SELF_SERVICE';
COMMENT ON COLUMN ai_suggestions.status IS 'Жизненный цикл подсказки от ожидания до решения агента';
COMMENT ON COLUMN ai_suggestions.confidence IS 'Уверенность модели от 0 до 1';
COMMENT ON COLUMN ai_suggestions.source_event_id IS 'Идентификатор события Kafka для идемпотентности';

COMMENT ON TABLE knowledge_articles IS 'Статьи базы знаний';
COMMENT ON COLUMN knowledge_articles.status IS 'DRAFT, PUBLISHED или ARCHIVED';
COMMENT ON COLUMN knowledge_articles.search_vector IS 'Полнотекстовый вектор по русскому языку: заголовок важнее текста';

COMMENT ON TABLE notifications IS 'Уведомления пользователей внутри приложения';
COMMENT ON COLUMN notifications.is_read IS 'Признак прочтения';
COMMENT ON COLUMN notifications.source_event_id IS 'Идентификатор исходного события для идемпотентной доставки';

COMMENT ON TABLE ticket_feedback IS 'Одна оценка качества на обращение';
COMMENT ON COLUMN ticket_feedback.rating IS 'Оценка от 1 до 5';

COMMENT ON TABLE outbox_events IS 'Транзакционный исходящий журнал для публикации в Kafka';
COMMENT ON COLUMN outbox_events.status IS 'NEW — ждёт отправки, PUBLISHED — отправлено, FAILED — исчерпаны попытки';
COMMENT ON COLUMN outbox_events.payload IS 'Тело события в JSON';

COMMENT ON TABLE system_settings IS 'Настройки, которые администратор меняет без перезапуска';
COMMENT ON COLUMN system_settings.setting_key IS 'Ключ настройки, например ai.enabled';
COMMENT ON COLUMN system_settings.value_type IS 'Тип значения: BOOLEAN, INTEGER, DECIMAL или STRING';
COMMENT ON COLUMN system_settings.setting_value IS 'Строковое представление значения заявленного типа';
