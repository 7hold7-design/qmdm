-- Действия при входе/выходе из геозоны (geofence actions).
--
-- Контекст: геозоны (V27) уже фиксируют СОБЫТИЕ пересечения границы и создают оповещение,
-- но не умеют на это событие РЕАГИРОВАТЬ. Коммерческие MDM/EMM (SOTI, SafeMobile) позволяют
-- привязать к зоне действие (сменить конфигурацию, заблокировать экран и т.п.);
-- это был пробел (memory-bank/competitive-analysis.md §2/§5, G5, план plan-geofence-actions.md).
--
-- Схема:
--   * `geofences.actions`                — JSONB-список действий ([{trigger, actionType, ...}, ...]);
--   * `geofences.allow_dangerous_actions` — разрешил ли админ опасные действия в этой зоне
--                                           (по умолчанию FALSE: безопасный дефолт, §3.2 04-security-mdm.md);
--   * `geofence_device_state.pending_inside_count` — счётчик подряд идущих точек на новой стороне
--                                           (антидребезг: действие срабатывает после N подтверждений);
--   * `geofence_device_state.last_action_at`       — время последнего действия (cooldown).
--
-- Значения по умолчанию безопасны: без флага опасные действия недоступны; без счётчика
-- поведение прежних зон не меняется (обратная совместимость).
--
-- Секретов таблицы не содержат: действия — только идентификаторы/типы команд и конфигураций.

ALTER TABLE geofences ADD COLUMN IF NOT EXISTS actions JSONB;
ALTER TABLE geofences ADD COLUMN IF NOT EXISTS allow_dangerous_actions BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE geofence_device_state ADD COLUMN IF NOT EXISTS pending_inside_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE geofence_device_state ADD COLUMN IF NOT EXISTS last_action_at TIMESTAMP;

COMMENT ON COLUMN geofences.actions IS 'Действия при входе/выходе (JSONB-массив [{trigger, actionType, configurationId?, commandType?, parameters?, messageType?, delaySeconds?, enabled}]); данные вводит админ — валидируются';
COMMENT ON COLUMN geofences.allow_dangerous_actions IS 'Разрешены ли в этой зоне ОПАСНЫЕ действия (wipe/reboot/lock/reset/clear-data). По умолчанию FALSE; задаёт только ADMIN';
COMMENT ON COLUMN geofence_device_state.pending_inside_count IS 'Сколько подряд идущих точек подтверждают новую сторону (антидребезг на границе зоны)';
COMMENT ON COLUMN geofence_device_state.last_action_at IS 'Когда последний раз применялось действие по этой зоне (cooldown)';
