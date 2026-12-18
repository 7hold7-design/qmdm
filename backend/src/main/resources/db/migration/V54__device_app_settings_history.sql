-- Журнал изменений «Настроек приложений» (техдолг №45.3, срез 3).
-- Append-only: строка пишется ТОЛЬКО при изменении/появлении/исчезновении значения.
-- Источник: снимок applicationSettings в POST /rest/public/sync/info (R3), который сервер
-- сравнивает с предыдущим снимком из devices.info (см. DeviceService.processDeviceInfo).
--
-- Часовой пояс (03-api-contracts.md §1.4): detected_at — «стенное» время сервера (TIMESTAMP,
-- без зоны) — как device_log.received_at и push_history.created_at.
CREATE TABLE IF NOT EXISTS device_app_settings_history (
    id            BIGSERIAL PRIMARY KEY,
    device_number VARCHAR(128) NOT NULL,   -- {number} из URL = devices.device_id (номер устройства)
    device_id     VARCHAR(255),            -- devices.id (UUID), резолвится на сервере
    package_id    VARCHAR(255) NOT NULL,
    setting_name  VARCHAR(255) NOT NULL,
    setting_value TEXT,                    -- санитизированное значение; NULL для change_type = 'REMOVED'
    change_type   VARCHAR(16)  NOT NULL,   -- FIRST_SEEN | CHANGED | REMOVED
    reported_at   BIGINT,                  -- lastUpdate с устройства (клампится политикой)
    detected_at   TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- Основной запрос: таймлайн по конкретной настройке/устройству.
CREATE INDEX IF NOT EXISTS idx_dash_dev_key_ts
    ON device_app_settings_history (device_number, package_id, setting_name, detected_at DESC);
-- Список последних изменений устройства.
CREATE INDEX IF NOT EXISTS idx_dash_dev_ts
    ON device_app_settings_history (device_number, detected_at DESC);
-- Ретеншен (отбор по сроку).
CREATE INDEX IF NOT EXISTS idx_dash_detected
    ON device_app_settings_history (detected_at);

-- Срок хранения истории настроек (ретеншен), дефолт 90 дней. 0 — не удалять.
-- Ключ читает RetentionSettingsService, чистит AppSettingsHistoryRetentionJob.
INSERT INTO app_settings (key, value, description) VALUES
    ('retention.app.settings.history.days',
     '90',
     'Срок хранения истории изменений «Настроек приложений» (дни). 0 — не удалять')
ON CONFLICT (key) DO NOTHING;
