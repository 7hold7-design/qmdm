-- Геолокация устройства (техдолг №19).
--
-- Контекст: клиент (`LocationSenderWorker`) исправно выгружает координаты на
-- POST/PUT /rest/plugins/devicelocations/public/update/{number}, но серверный эндпоинт
-- только логировал их — данные терялись. Таблица отсутствовала.
--
-- Теперь точки сохраняются; ретеншен — LocationRetentionJob (по configurations.detailed_info_retention_days).

CREATE TABLE IF NOT EXISTS device_locations (
    id          BIGSERIAL        PRIMARY KEY,
    device_id   VARCHAR(128)     NOT NULL,   -- {number} из URL = devices.device_id
    lat         DOUBLE PRECISION NOT NULL,
    lon         DOUBLE PRECISION NOT NULL,
    ts          BIGINT           NOT NULL,   -- timestamp точки на устройстве (epoch millis)
    received_at TIMESTAMPTZ      NOT NULL DEFAULT now()
);

-- Частый запрос: «последние точки устройства»
CREATE INDEX IF NOT EXISTS idx_dloc_device_ts ON device_locations (device_id, ts DESC);
-- Ретеншен и отчёты по периоду приёма
CREATE INDEX IF NOT EXISTS idx_dloc_received  ON device_locations (received_at);

COMMENT ON TABLE  device_locations IS 'Точки геолокации, выгруженные Android-клиентом';
COMMENT ON COLUMN device_locations.ts IS 'Время точки на устройстве (epoch millis, недоверенное — валидируется на сервере)';
COMMENT ON COLUMN device_locations.received_at IS 'Время приёма на сервере (используется для ретеншена)';
