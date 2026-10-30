ALTER TABLE tickets
    ADD COLUMN sla_paused_minutes INT NOT NULL DEFAULT 0;

ALTER TABLE tickets
    ADD CONSTRAINT ck_tickets_sla_paused_minutes CHECK (sla_paused_minutes >= 0);

COMMENT ON COLUMN tickets.sla_paused_minutes IS
    'Накопленные рабочие минуты пауз SLA. При возобновлении и смене приоритета прибавляются к нормативу, отсчитанному от момента создания';
