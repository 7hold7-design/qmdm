-- Журнал устройств (приём логов от MDM-клиента)
-- См. POST /rest/plugins/devicelog/log/list/{number}

CREATE TABLE IF NOT EXISTS device_log (
    id            BIGSERIAL PRIMARY KEY,
    device_number VARCHAR(128) NOT NULL,      -- {number} из URL = device_id в devices
    device_id     VARCHAR(128),               -- резолвится на сервере (может совпадать с device_number)
    timestamp     BIGINT       NOT NULL,      -- timestamp из RemoteLogItem (мс)
    log_level     INTEGER      NOT NULL,      -- 2..6 (VERBOSE..ERROR) или значения Const.LOG_*
    package_id    VARCHAR(255),
    message       TEXT,
    received_at   TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- Индексы под фильтры, которые использует DeviceLogService
CREATE INDEX IF NOT EXISTS idx_dlog_device_number ON device_log (device_number);
CREATE INDEX IF NOT EXISTS idx_dlog_device_id     ON device_log (device_id);
CREATE INDEX IF NOT EXISTS idx_dlog_timestamp     ON device_log (timestamp DESC);
CREATE INDEX IF NOT EXISTS idx_dlog_level         ON device_log (log_level);
CREATE INDEX IF NOT EXISTS idx_dlog_package       ON device_log (package_id);

-- Композитный индекс для частого запроса "логи устройства за период"
CREATE INDEX IF NOT EXISTS idx_dlog_device_ts     ON device_log (device_number, timestamp DESC);

-- FK на devices (по device_id, как в commands). Если device_id может быть NULL — ON DELETE SET NULL.
-- Раскомментируйте, если хотите целостность (в commands FK уже есть, стиль совпадает):
-- ALTER TABLE device_log
--     ADD CONSTRAINT fk_dlog_device
--     FOREIGN KEY (device_number) REFERENCES devices(device_id) ON DELETE CASCADE;

