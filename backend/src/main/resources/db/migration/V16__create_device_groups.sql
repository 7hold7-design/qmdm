-- 1) Колонка color
ALTER TABLE device_groups ADD COLUMN IF NOT EXISTS color VARCHAR(20);

-- 2) Убираем возможные дубликаты name (на случай ручных вставок),
--    оставляем самую раннюю запись.
DELETE FROM device_groups dg
USING device_groups dg2
WHERE dg.name = dg2.name
  AND dg.created_at > dg2.created_at;

-- 3) Уникальность name
CREATE UNIQUE INDEX IF NOT EXISTS ux_device_groups_name ON device_groups (name);

-- 4) Индекс на devices.group_id
CREATE INDEX IF NOT EXISTS idx_devices_group_id ON devices (group_id);
