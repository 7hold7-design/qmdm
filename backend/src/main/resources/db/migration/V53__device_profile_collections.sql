-- Коллекции профилей (Phase 3) — V53.
--
-- ЧТО ЭТО. Профиль может управлять не только одиночными настройками, но и СПИСКАМИ устройства:
-- приложениями, файлами, точками доступа (APN), действиями и настройками приложений.
--
-- ЗАЧЕМ. Без этого «этому киоску добавить одно приложение к базовому списку» снова требовало бы
-- копии конфигурации: приложения и файлы описываются дочерними таблицами конфигурации и профилю
-- недоступны (ADR-022 §2.7).
--
-- МОДЕЛЬ. Одна строка = один элемент: вид (kind), стратегия профиля для этого вида (strategy),
-- ключ идентичности (item_key) и payload — JSON ТОГО ЖЕ DTO, что уходит устройству
-- (ServerConfig.Application / RemoteFile / ApnSettings / Action / ApplicationSetting).
-- «Вторая конфигурация» не заводится: элемент читается теми же DTO, что и в конфигурации.
--
-- СТРАТЕГИИ (реализация — CollectionMergePolicy):
--   ADD     — элементы профиля добавляются к базовым; одноимённый (по item_key) переопределяется;
--   EXCLUDE — из базовых удаляются элементы с указанными item_key (payload не нужен);
--   REPLACE — база по этому виду отбрасывается, остаются только элементы профиля.
-- Порядок: база (конфигурация) → профили от сильнейшего к слабейшему (EffectiveSettingsResolver.ORDER).
--
-- ЦЕЛОСТНОСТЬ/СОВМЕСТИМОСТЬ. Уникальность (profile_id, kind, item_key) — повторный импорт профиля
-- не плодит дубли. Миграция аддитивна: без строк в таблице поведение прежнее.
--
-- Типы колонок заданы ЯВНО (VARCHAR + длина): ddl-auto: validate сверяет тип (инциденты V47/V48).

CREATE TABLE IF NOT EXISTS device_profile_collections (
    id         BIGSERIAL    PRIMARY KEY,
    profile_id VARCHAR(255) NOT NULL REFERENCES device_profiles (id) ON DELETE CASCADE,
    kind       VARCHAR(32)  NOT NULL,
    strategy   VARCHAR(16)  NOT NULL,
    item_key   VARCHAR(255) NOT NULL,
    payload    JSONB,
    position   INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT ux_device_profile_collections_item UNIQUE (profile_id, kind, item_key),
    CONSTRAINT ck_device_profile_collections_strategy CHECK (strategy IN ('ADD', 'EXCLUDE', 'REPLACE'))
);

-- Сборка конфигурации устройства читает коллекции всех применимых профилей — по profile_id.
CREATE INDEX IF NOT EXISTS ix_device_profile_collections_profile
    ON device_profile_collections (profile_id);

COMMENT ON TABLE device_profile_collections IS
    'Элементы коллекций профиля (приложения/файлы/APN/действия/настройки приложений) со стратегией ADD|EXCLUDE|REPLACE';
COMMENT ON COLUMN device_profile_collections.item_key IS
    'Ключ идентичности элемента: pkg | path | entryName | action|packageId | packageId|name';
COMMENT ON COLUMN device_profile_collections.payload IS
    'Элемент как JSON DTO конфигурации (ServerConfig.*); для стратегии EXCLUDE не требуется';
