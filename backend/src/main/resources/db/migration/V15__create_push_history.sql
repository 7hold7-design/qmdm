CREATE TABLE push_history (
    id              BIGSERIAL PRIMARY KEY,
    device_id       VARCHAR(255) NOT NULL,
    push_type       VARCHAR(64)  NOT NULL,
    payload         TEXT,
    status          VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    error_message   TEXT,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    sent_at         TIMESTAMP
);
CREATE INDEX idx_push_history_device  ON push_history (device_id);
CREATE INDEX idx_push_history_created ON push_history (created_at DESC);
