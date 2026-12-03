-- Инвентарь установленных приложений устройства (снимок для импорта в конфигурацию).
--
-- Контекст: чтобы добавить системное приложение в конфигурацию, администратору нужно
-- сперва УВИДЕТЬ, что вообще установлено на устройстве. Клиент (HMDM-форк) присылал
-- только те приложения, которые уже перечислены в конфигурации, поэтому «сканировать
-- телефон» было нельзя.
--
-- Механизм (зеркало B3, LIST_FILES):
--   * панель создаёт команду SCAN_APPS → push `scanApps`;
--   * устройство сканирует PackageManager (разрешение QUERY_ALL_PACKAGES уже объявлено)
--     и присылает снимок на PUT /rest/plugins/deviceapps/list/{number};
--   * панель показывает список (GET /api/devices/{deviceId}/apps), администратор выбирает
--     приложения и импортирует их в конфигурацию (POST .../apps/import).
--
-- ХРАНЕНИЕ. Снимок — это НЕ файл, а структурированный ответ (десятки–сотни записей),
-- поэтому хранится отдельно от артефактов (как device_file_listings) и «протухает» сам:
-- срок хранения задаётся отдельной несекретной настройкой и по умолчанию — сутки.

CREATE TABLE IF NOT EXISTS device_apps (
    id         BIGSERIAL     PRIMARY KEY,
    device_id  VARCHAR(255)  NOT NULL,              -- devices.device_id (не UUID)
    entries    JSONB,                               -- [{pkg,name,version,system,enabled}, ...]
    truncated  BOOLEAN       NOT NULL DEFAULT FALSE, -- список обрезан по лимиту
    command_id VARCHAR(255),
    created_at TIMESTAMP     NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_device_apps_device  ON device_apps (device_id);
CREATE INDEX IF NOT EXISTS idx_device_apps_created ON device_apps (created_at DESC);

COMMENT ON TABLE  device_apps IS 'Снимки списка установленных приложений устройства (ответ на команду SCAN_APPS)';
COMMENT ON COLUMN device_apps.entries IS 'Записи приложений (JSON); имена/версии валидируются на сервере — данные устройства недоверенные';
COMMENT ON COLUMN device_apps.truncated IS 'TRUE, если список был обрезан по лимиту (UI обязан это показать)';

INSERT INTO app_settings (key, value, description) VALUES
    ('deviceapps.retention.days',
     '1',
     'Срок хранения снимков списка приложений устройства (дни). 0 — не удалять автоматически')
ON CONFLICT (key) DO NOTHING;
