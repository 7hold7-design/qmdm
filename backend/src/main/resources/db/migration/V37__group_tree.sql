-- V37: дерево групп (компании и проекты).
--
-- Колонка device_groups.parent_id и FK на себя существуют с V1, но приложение её не использовало
-- (в сущности Group поля не было). Здесь «включаем» иерархию и добавляем узлу конфигурацию
-- по умолчанию: её получает устройство, разворачиваемое в эту компанию/проект
-- (см. DeviceService: enrollment по groups).
--
-- Миграция идемпотентна и безопасна для существующих данных: сейчас в базе единицы групп,
-- автоматический перенос под корень НЕ выполняется — это осознанное действие владельца в панели.

-- 1) Индекс по родителю: спуск/подъём по дереву, «дети узла».
CREATE INDEX IF NOT EXISTS idx_device_groups_parent ON device_groups (parent_id);

-- 2) Уникальность имени В ПРЕДЕЛАХ родителя (было: глобальная ux_device_groups_name).
--    Сначала разводим возможные коллизии: в одном родителе имена не должны совпадать без учёта регистра.
WITH ranked AS (
    SELECT id,
           name,
           row_number() OVER (PARTITION BY COALESCE(parent_id, ''), lower(name)
                              ORDER BY created_at, id) AS rn
    FROM device_groups
)
UPDATE device_groups g
SET name = left(g.name, 240) || ' (' || r.rn || ')'
FROM ranked r
WHERE g.id = r.id AND r.rn > 1;

DROP INDEX IF EXISTS ux_device_groups_name;
CREATE UNIQUE INDEX IF NOT EXISTS ux_device_groups_parent_name
    ON device_groups (COALESCE(parent_id, ''), lower(name));

-- 3) «Конфигурация по умолчанию» узла. ON DELETE SET NULL — удаление конфигурации не ломает дерево.
ALTER TABLE device_groups
    ADD COLUMN IF NOT EXISTS default_configuration_id VARCHAR(255);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_device_groups_default_configuration') THEN
        ALTER TABLE device_groups
            ADD CONSTRAINT fk_device_groups_default_configuration
            FOREIGN KEY (default_configuration_id) REFERENCES configurations (id) ON DELETE SET NULL;
    END IF;
END $$;

-- 4) Корень дерева «My Company»: точка входа для компаний и проектов.
INSERT INTO device_groups (id, name, description, created_at, updated_at)
SELECT gen_random_uuid()::text, 'My Company', 'Корневая группа: компании и проекты', now(), now()
WHERE NOT EXISTS (SELECT 1 FROM device_groups WHERE parent_id IS NULL AND lower(name) = lower('My Company'));

COMMENT ON COLUMN device_groups.parent_id IS 'Родитель в дереве групп (NULL — корень)';
COMMENT ON COLUMN device_groups.default_configuration_id IS
    'Конфигурация по умолчанию для устройств, разворачиваемых в этот узел (enrollment по groups)';
