-- V47: Второй фактор (TOTP) для входа в веб-панель (этап 2).
-- Аддитивно и идемпотентно: существующие пользователи получают totp_enabled = FALSE.
-- Секрет хранится ТОЛЬКО зашифрованным (AES-256-GCM, ключ QMDM_TOTP_ENC_KEY) — ADR-016 §3.1.
-- Решения владельца (ADR-016 §6): 2FA обязательна для ROLE_ADMIN, добровольна для остальных;
-- календарной отсечки нет — принудительный онбординг при следующем входе (TOTP_SETUP_REQUIRED).

ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_secret_enc      TEXT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_enabled         BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_confirmed_at    TIMESTAMP WITHOUT TIME ZONE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_recovery_hashes TEXT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_last_step       BIGINT;

COMMENT ON COLUMN users.totp_secret_enc IS
    'Секрет TOTP: шифротекст v1:<base64(iv)>:<base64(ct+tag)> (AES-256-GCM, ключ QMDM_TOTP_ENC_KEY). Открытый секрет в БД не хранится.';
COMMENT ON COLUMN users.totp_enabled IS
    'Второй фактор включён и подтверждён (totp_confirmed_at заполнен). Для ROLE_ADMIN обязателен (ADR-016 §6).';
COMMENT ON COLUMN users.totp_confirmed_at IS
    'Момент подтверждения привязки приложения-аутентификатора (первый верный код).';
COMMENT ON COLUMN users.totp_recovery_hashes IS
    'Одноразовые коды восстановления: SHA-256 hex по одному в строке (дефисы игнорируются при проверке). Использованный код удаляется — одноразовость.';
COMMENT ON COLUMN users.totp_last_step IS
    'Шаг времени последнего принятого кода — replay-guard (RFC 6238).';

CREATE TABLE IF NOT EXISTS totp_challenges (
    id         VARCHAR(36)                  PRIMARY KEY,
    user_id    VARCHAR(36)                  NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash CHAR(64)                     NOT NULL,
    purpose    VARCHAR(16)                  NOT NULL,
    attempts   INTEGER                      NOT NULL DEFAULT 0,
    used_at    TIMESTAMP WITHOUT TIME ZONE,
    expires_at TIMESTAMP WITHOUT TIME ZONE  NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE  NOT NULL DEFAULT now(),
    CONSTRAINT ck_totp_challenges_purpose CHECK (purpose IN ('LOGIN', 'SETUP'))
);

COMMENT ON TABLE totp_challenges IS
    'Короткоживущие challenge/setup-токены второго фактора: сам секрет не хранится, только SHA-256 (ADR-016 §3.3).';
COMMENT ON COLUMN totp_challenges.token_hash IS
    'SHA-256 hex опакового токена (32 байта SecureRandom -> 43 симв. Base64url -> 64 hex).';
COMMENT ON COLUMN totp_challenges.purpose IS
    'LOGIN — второй шаг входа (TTL 5 мин); SETUP — привязка/перепривязка секрета (TTL 10 мин).';

CREATE INDEX IF NOT EXISTS ix_totp_challenges_hash ON totp_challenges (token_hash);
CREATE INDEX IF NOT EXISTS ix_totp_challenges_user ON totp_challenges (user_id, purpose);
