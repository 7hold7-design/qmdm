-- Режим «Потеряно» (Lost Mode) -- анти-кража устройства (V66).
--
-- Контекст: администратор помечает КОНКРЕТНОЕ устройство как утерянное/украденное. Клиент
-- блокирует экран, показывает контактные данные для возврата и форсирует слежение (частые фиксы).
--
-- ПОЧЕМУ per-device, а не поле конфигурации: потеря -- свойство конкретного экземпляра, а одна
-- конфигурация используется всем парком (ADR-020/022). Прецедент -- devices.bound_iccid (V55).
--
-- БЕЗОПАСНОСТЬ И СОВМЕСТИМОСТЬ: колонки NULLABLE/default, значение lost_mode=false у всех
-- существующих устройств -- поведение НЕ меняется. Режим переживает ребут и офлайн: клиент
-- применяет его из ServerConfig (durable), а push lostModeChanged лишь ускоряет доставку.
-- Типы заданы явно (Hibernate работает с ddl-auto: validate и сверяет тип колонки).

ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS lost_mode BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS lost_message VARCHAR(500);

ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS lost_contact_phone VARCHAR(64);

ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS lost_contact_email VARCHAR(255);

ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS lost_activated_at TIMESTAMP WITHOUT TIME ZONE;

ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS lost_activated_by VARCHAR(255);

COMMENT ON COLUMN devices.lost_mode IS
    'Режим «Потеряно» (анти-кража): блокировка экрана + контакты для возврата + форсированное слежение';
COMMENT ON COLUMN devices.lost_message IS
    'Сообщение на экране потери (недоверенный текст, без секретов). NULL -- использовать строку по умолчанию';
COMMENT ON COLUMN devices.lost_contact_phone IS
    'Телефон для возврата устройства (показывается на экране потери). NULL -- не показывать';
COMMENT ON COLUMN devices.lost_contact_email IS
    'E-mail для возврата устройства (показывается на экране потери). NULL -- не показывать';
COMMENT ON COLUMN devices.lost_activated_at IS
    'Когда режим включён (для аудита и панели). NULL -- режим не активен';
COMMENT ON COLUMN devices.lost_activated_by IS
    'Логин администратора, включившего режим. NULL -- не активен';
