-- Этап 2 рассылки сообщений (memory-bank/plan-fleet-messages.md): история рассылок,
-- статистика доставки и отмена недоставленных.
--
-- Зачем отдельная таблица `messages`: команда создаётся на каждое устройство, поэтому «одна
-- рассылка» иначе не существует как объект — её нельзя ни показать в истории, ни отменить.
-- Текст хранится здесь один раз (в `commands.parameters` он дублируется для доставки).
--
-- Колонка `commands.message_id` (вместо разбора JSONB) нужна для агрегатов и отмены:
-- запросы по `parameters->>'messageId'` были бы native-SQL (риск типа-инференса виден только
-- на проде), а с явной колонкой и индексом агрегат считается обычным JPQL.

CREATE TABLE IF NOT EXISTS messages (
    id          VARCHAR(36)  PRIMARY KEY NOT NULL,
    created_by  VARCHAR(128),
    title       VARCHAR(120),
    body        TEXT,
    severity    VARCHAR(16)  NOT NULL DEFAULT 'INFO',
    require_ack BOOLEAN      NOT NULL DEFAULT FALSE,
    target      VARCHAR(16)  NOT NULL,
    target_id   VARCHAR(64),
    recipients  INTEGER      NOT NULL DEFAULT 0,
    truncated   BOOLEAN      NOT NULL DEFAULT FALSE,
    cancelled   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP    NOT NULL DEFAULT now(),
    expires_at  TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_messages_created_at ON messages (created_at DESC);

ALTER TABLE commands ADD COLUMN IF NOT EXISTS message_id VARCHAR(36);

CREATE INDEX IF NOT EXISTS idx_commands_message_id ON commands (message_id);

COMMENT ON TABLE messages IS 'Рассылки сообщений администратора: текст хранится один раз, доставка — в commands (message_id)';
COMMENT ON COLUMN commands.message_id IS 'Рассылка (messages.id) для команд SHOW_MESSAGE; NULL — команда создана не рассылкой';
