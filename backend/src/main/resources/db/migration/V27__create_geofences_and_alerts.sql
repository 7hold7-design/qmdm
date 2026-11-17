-- Геозоны и оповещения (Спринт B, B2).
--
-- Контекст: точка геолокации уже сохраняется (V22) и показывается на карте, но MDM
-- не отвечал на вопрос «устройство вышло за пределы разрешённой зоны?». Коммерческие
-- MDM/EMM (SOTI, SafeMobile) умеют geo-fencing и оповещения — это был пробел
-- (см. memory-bank/competitive-analysis.md §2/§5, Спринт B п.2).
--
-- Схема:
--   * `geofences`              — сама зона (CIRCLE: центр+радиус; POLYGON: список вершин)
--                                + область применения (группа/конфигурация, обе пусты = весь парк);
--   * `geofence_device_state`  — последнее известное положение устройства относительно зоны
--                                (нужно, чтобы фиксировать СОБЫТИЕ перехода, а не «внутри» каждый раз);
--   * `alerts`                 — журнал оповещений (вход/выход из зоны), с подтверждением админом.
--
-- Секретов таблицы не содержат: каналы доставки (webhook URL, SMTP) настраиваются
-- переменными окружения (.clinerules/04-security-mdm.md §4), в БД лежат только
-- НЕсекретные флаги и список адресов получателей.

-- ================= Геозоны =================

CREATE TABLE IF NOT EXISTS geofences (
    id               VARCHAR(255)     PRIMARY KEY,
    name             VARCHAR(255)     NOT NULL,
    description      VARCHAR(1000),
    kind             VARCHAR(16)      NOT NULL,   -- CIRCLE | POLYGON
    center_lat       DOUBLE PRECISION,            -- CIRCLE: широта центра
    center_lon       DOUBLE PRECISION,            -- CIRCLE: долгота центра
    radius_m         INTEGER,                     -- CIRCLE: радиус в метрах
    points           JSONB,                       -- POLYGON: [{"lat":..,"lon":..}, ...]
    group_id         VARCHAR(255),                -- NULL = любая группа
    configuration_id VARCHAR(255),                -- NULL = любая конфигурация
    enabled          BOOLEAN          NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMP        NOT NULL DEFAULT now(),
    updated_at       TIMESTAMP        NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_geofences_enabled ON geofences (enabled);
CREATE INDEX IF NOT EXISTS idx_geofences_group   ON geofences (group_id);

COMMENT ON TABLE  geofences IS 'Геозоны (geo-fencing): область и правило оповещения о пересечении границы';
COMMENT ON COLUMN geofences.kind IS 'Тип зоны: CIRCLE (центр+радиус) или POLYGON (список вершин)';
COMMENT ON COLUMN geofences.points IS 'Вершины полигона в виде JSON ([{"lat":..,"lon":..}]); данные вводит админ — валидируются';
COMMENT ON COLUMN geofences.group_id IS 'Область применения: группа устройств (NULL — любая группа)';
COMMENT ON COLUMN geofences.configuration_id IS 'Область применения: конфигурация (NULL — любая)';

-- ================= Состояние «внутри/снаружи» =================
--
-- Без этой таблицы каждое измерение координат давало бы оповещение («устройство внутри»),
-- а нужно СОБЫТИЕ пересечения границы. Храним последнее состояние и сравниваем с новым.

CREATE TABLE IF NOT EXISTS geofence_device_state (
    id          BIGSERIAL        PRIMARY KEY,
    geofence_id VARCHAR(255)     NOT NULL,
    device_id   VARCHAR(255)     NOT NULL,   -- devices.device_id
    inside      BOOLEAN          NOT NULL,
    last_ts     BIGINT,                      -- время точки на устройстве (epoch millis)
    updated_at  TIMESTAMP        NOT NULL DEFAULT now(),
    CONSTRAINT ux_geofence_device_state UNIQUE (geofence_id, device_id)
);

COMMENT ON TABLE geofence_device_state IS 'Последнее положение устройства относительно геозоны (для фиксации перехода)';

-- ================= Оповещения =================

CREATE TABLE IF NOT EXISTS alerts (
    id              BIGSERIAL        PRIMARY KEY,
    type            VARCHAR(32)      NOT NULL,   -- GEOFENCE_ENTER | GEOFENCE_EXIT | ...
    severity        VARCHAR(16)      NOT NULL DEFAULT 'WARNING',
    geofence_id     VARCHAR(255),
    geofence_name   VARCHAR(255),                -- денормализация: имя зоны на момент события
    device_id       VARCHAR(255)     NOT NULL,   -- devices.device_id
    message         VARCHAR(512),
    lat             DOUBLE PRECISION,
    lon             DOUBLE PRECISION,
    ts              BIGINT,                      -- время точки на устройстве (epoch millis)
    acknowledged    BOOLEAN          NOT NULL DEFAULT FALSE,
    acknowledged_at TIMESTAMP,
    acknowledged_by VARCHAR(128),
    created_at      TIMESTAMP        NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_alerts_created  ON alerts (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_alerts_device   ON alerts (device_id);
CREATE INDEX IF NOT EXISTS idx_alerts_geofence ON alerts (geofence_id);
CREATE INDEX IF NOT EXISTS idx_alerts_unack    ON alerts (acknowledged);
CREATE INDEX IF NOT EXISTS idx_alerts_type     ON alerts (type);

COMMENT ON TABLE  alerts IS 'Журнал оповещений MDM (геозоны); секретов не содержит';
COMMENT ON COLUMN alerts.acknowledged_by IS 'Логин администратора, подтвердившего оповещение (пароль/токен не пишутся)';

-- ================= Несекретные параметры оповещений =================
--
-- Webhook URL в БД НЕ хранится: адрес может содержать токен (Slack/Mattermost/собственный
-- эндпоинт) — только переменная окружения QMDM_ALERT_WEBHOOK_URL.
-- Здесь — флаги включения и список получателей (не секрет).

INSERT INTO app_settings (key, value, description) VALUES
    ('alerts.geofence.enabled',
     'true',
     'Включена ли оценка геозон и создание оповещений'),
    ('alerts.webhook.enabled',
     'false',
     'Включена ли отправка оповещений на webhook (адрес — только из окружения: QMDM_ALERT_WEBHOOK_URL)'),
    ('alerts.email.enabled',
     'false',
     'Включена ли отправка оповещений по e-mail (SMTP-доступы — только из окружения)'),
    ('alerts.email.recipients',
     '',
     'Получатели оповещений по e-mail (через запятую). Не секрет, но персональные данные сотрудников'),
    ('alerts.retention.days',
     '90',
     'Срок хранения оповещений (дни). 0 — не удалять автоматически')
ON CONFLICT (key) DO NOTHING;
