-- V50: Состояние accessibility-сервиса MDM на устройстве (P3, plan-monitoring-inactive.md).
--
-- Зачем: мониторинг приложений вне списка (blockUnlistedApps) и удалённый снимок экрана
-- (REQUEST_SCREENSHOT / G10) работают только при активном accessibility-сервисе MDM. Если сервис
-- выключен — или права WRITE_SECURE_SETTINGS нет, и включить его невозможно вовсе — мониторинг
-- молча не работает, и панель об этом не знала (слепую зону ловили вручную).
--
-- Аддитивно и БЕЗ DEFAULT: NULL = «устройство не сообщало» (старый APK), это НЕ «выключено».
-- Иначе на парке появились бы ложные нарушения соответствия. Поведение — как у V49 (totp_enabled).
ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_accessibility_enabled    BOOLEAN;
ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_accessibility_can_enable BOOLEAN;

COMMENT ON COLUMN devices.security_accessibility_enabled IS
    'Фактическое состояние accessibility-сервиса MDM (true/false). NULL — устройство не сообщало (старый APK), а не «выключено».';
COMMENT ON COLUMN devices.security_accessibility_can_enable IS
    'Может ли устройство включить сервис само (выдано WRITE_SECURE_SETTINGS). false — включить нельзя: неустранимая слепая зона мониторинга.';
