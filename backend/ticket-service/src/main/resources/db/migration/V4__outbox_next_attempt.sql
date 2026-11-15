-- Этап 3: время следующей попытки публикации события из outbox.
ALTER TABLE outbox_events
    ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now();

COMMENT ON COLUMN outbox_events.next_attempt_at IS 'Не раньше этого момента публикатор повторит отправку (экспоненциальная задержка)';

CREATE INDEX ix_outbox_status_next_attempt ON outbox_events (status, next_attempt_at);
