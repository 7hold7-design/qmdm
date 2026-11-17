-- Compliance-политики: соответствие устройства требованиям безопасности.
--
-- Контекст: MDM располагает данными о состоянии парка (API level, detailed info,
-- last_seen), но не отвечал на вопрос «какие устройства нарушают политику?» —
-- администратор проверял это вручную. Задача B1.1 — считать статус на СУЩЕСТВУЮЩИХ
-- данных (без изменения Android-клиента), чтобы сразу получить работающий инструмент.
--
-- Схема:
--   * `configurations.compliance_*` — политика (какой набор требований предъявлять);
--   * `devices.compliance_*`        — результат последней оценки (денормализация:
--     список устройств фильтруется/сортируется по статусу без пересчёта на каждый запрос).
--
-- Оценка выполняется `ComplianceEvaluator` (чистая логика): при приёме detailed info,
-- при enrollment, при смене конфигурации и ночным джобом (ловит «устаревание» — offline).
-- Секретов не содержит.

-- ================= Политики (на конфигурации) =================

ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS compliance_enabled            BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS compliance_min_api_level      INTEGER,
    ADD COLUMN IF NOT EXISTS compliance_require_gps        BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS compliance_require_wifi       BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS compliance_forbid_bluetooth   BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS compliance_forbid_usb_storage BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS compliance_min_battery_level  INTEGER,
    ADD COLUMN IF NOT EXISTS compliance_max_stale_hours    INTEGER;

COMMENT ON COLUMN configurations.compliance_enabled IS
    'Включена ли оценка соответствия политике для устройств этой конфигурации';
COMMENT ON COLUMN configurations.compliance_min_api_level IS
    'Минимальный требуемый Android API level (ниже — нарушение)';
COMMENT ON COLUMN configurations.compliance_max_stale_hours IS
    'Через сколько часов без связи устройство считается нарушителем (offline)';

-- ================= Результат оценки (на устройстве) =================

ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS compliance_status       VARCHAR(16),
    ADD COLUMN IF NOT EXISTS compliance_violations   VARCHAR(512),
    ADD COLUMN IF NOT EXISTS compliance_checked_at   TIMESTAMP;

COMMENT ON COLUMN devices.compliance_status IS
    'Результат оценки: OK | VIOLATION | UNKNOWN (NULL — политика не применяется)';
COMMENT ON COLUMN devices.compliance_violations IS
    'Коды нарушений через запятую (MIN_API_LEVEL,GPS_DISABLED,...); секретов не содержит';
COMMENT ON COLUMN devices.compliance_checked_at IS
    'Когда выполнялась последняя оценка соответствия';

-- Индекс под фильтр списка устройств (?compliance=VIOLATION) и отчёт.
CREATE INDEX IF NOT EXISTS idx_devices_compliance ON devices (compliance_status);
