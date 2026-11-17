-- Аудит действий администратора (панель).
--
-- Контекст: ранее аудит существовал только как log.warn("AUDIT: ...") для 4 опасных команд
-- (DeviceController). Общего журнала «кто/что/когда изменил» не было — требование
-- безопасности MDM (04-security-mdm.md §7).
--
-- Секреты, пароли, токены и подписи в details не пишутся.

CREATE TABLE IF NOT EXISTS audit_log (
    id          BIGSERIAL    PRIMARY KEY,
    user_id     VARCHAR(64),                    -- UUID пользователя (может быть null для device-контура)
    username    VARCHAR(128),                   -- имя пользователя на момент действия
    action      VARCHAR(64)  NOT NULL,          -- CREATE/UPDATE/DELETE/SEND_COMMAND/PUSH_SEND/...
    entity_type VARCHAR(64),                    -- DEVICE/CONFIGURATION/GROUP/APPLICATION/COMMAND/...
    entity_id   VARCHAR(160),
    details     JSONB,                          -- произвольный контекст (БЕЗ секретов)
    ip_address  VARCHAR(64),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_audit_created  ON audit_log (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_username ON audit_log (username);
CREATE INDEX IF NOT EXISTS idx_audit_action   ON audit_log (action);
CREATE INDEX IF NOT EXISTS idx_audit_entity   ON audit_log (entity_type, entity_id);

COMMENT ON TABLE  audit_log IS 'Журнал действий администратора (кто/что/когда); секреты не записываются';
COMMENT ON COLUMN audit_log.details IS 'Дополнительный контекст действия в виде JSON (без секретов и персональных данных сверх необходимого)';
