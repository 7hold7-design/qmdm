-- Профили устройств (SOTI-подобная модель) — V52.
--
-- ЧТО ЭТО. Профиль — именованный набор настроек-ПЕРЕОПРЕДЕЛЕНИЙ, который назначается
-- на группу (узел дерева) или на конкретное устройство и применяется ПОВЕРХ базовой
-- конфигурации. Профиль ИМЕЕТ ПРИОРИТЕТ НАД КОНФИГУРАЦИЕЙ.
--
-- ЗАЧЕМ. Раньше любое исключение («этим киоскам держать экран включённым») требовало
-- отдельной конфигурации, а конфигурация целиком задаёт и приложения, и сервер, и политики.
-- Профиль меняет ОДНО поле и не ломает остальное.
--
-- ПРИОРИТЕТ (реализация — EffectiveSettingsResolver):
--   1) профиль уровня DEVICE сильнее группового;
--   2) среди групповых — более ГЛУБОКИЙ узел сильнее родительского;
--   3) внутри одного уровня — поле priority (меньше = сильнее; задаётся порядком в панели);
--   4) при равенстве — по id профиля (детерминизм);
--   5) конфигурация устройства — база (самый низкий приоритет).
-- Слияние — ПО ПОЛЯМ: побеждает профиль с наивысшим приоритетом, который ЭТО поле задаёт.
--
-- БЕЗОПАСНОСТЬ. В profiles можно задать только поля из белого списка
-- (ProfileFieldRegistry, Phase 1 — настройки, влияющие на устройство). Опасные поля
-- (смена сервера newServerUrl, VPN-lockdown, restrictions, adminTotpAllowed и т.п.)
-- в Phase 1 НЕ принимаются; включение — Phase 2 и только на уровне отдельного устройства.
--
-- СОВМЕСТИМОСТЬ. Без назначенных профилей поведение прежнее: устройство получает
-- конфигурацию ровно как раньше (проверяется тестами резолвера). Миграция аддитивна —
-- откат кода не требует отката схемы.
--
-- Типы колонок заданы ЯВНО (VARCHAR + длина): Hibernate работает с ddl-auto: validate
-- и сверяет тип колонки (инциденты V47/V48: CHAR vs varchar, missing column).

CREATE TABLE IF NOT EXISTS device_profiles (
    id          VARCHAR(255) PRIMARY KEY,
    name        VARCHAR(255) NOT NULL,
    description VARCHAR(1000),
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by  VARCHAR(255),
    created_at  TIMESTAMP WITHOUT TIME ZONE,
    updated_at  TIMESTAMP WITHOUT TIME ZONE
);

-- Имя профиля уникально без учёта регистра (как у узлов дерева групп — функциональный индекс).
CREATE UNIQUE INDEX IF NOT EXISTS ux_device_profiles_name ON device_profiles (lower(name));

CREATE TABLE IF NOT EXISTS device_profile_settings (
    id         BIGSERIAL    PRIMARY KEY,
    profile_id VARCHAR(255) NOT NULL REFERENCES device_profiles (id) ON DELETE CASCADE,
    field_key  VARCHAR(64)  NOT NULL,
    value      VARCHAR(4096),
    CONSTRAINT ux_device_profile_settings_field UNIQUE (profile_id, field_key)
);

CREATE INDEX IF NOT EXISTS ix_device_profile_settings_profile
    ON device_profile_settings (profile_id);

CREATE TABLE IF NOT EXISTS device_profile_assignments (
    id         BIGSERIAL    PRIMARY KEY,
    profile_id VARCHAR(255) NOT NULL REFERENCES device_profiles (id) ON DELETE CASCADE,
    scope      VARCHAR(16)  NOT NULL,
    target_id  VARCHAR(255) NOT NULL,
    priority   INTEGER      NOT NULL DEFAULT 100,
    created_at TIMESTAMP WITHOUT TIME ZONE,
    CONSTRAINT ux_device_profile_assignments UNIQUE (profile_id, scope, target_id),
    CONSTRAINT ck_device_profile_assignments_scope CHECK (scope IN ('GROUP', 'DEVICE'))
);

-- Поиск применимых профилей идёт по цели (устройство / узел дерева) — это горячий путь
-- сборки конфигурации устройства (/rest/public/sync/configuration/{number}).
CREATE INDEX IF NOT EXISTS ix_device_profile_assignments_target
    ON device_profile_assignments (scope, target_id);

COMMENT ON TABLE device_profiles IS
    'Профили устройств: набор настроек-переопределений над конфигурацией (приоритет выше конфигурации)';
COMMENT ON TABLE device_profile_settings IS
    'Значения настроек профиля (field_key из белого списка ProfileFieldRegistry); пустое значение = поле не задано';
COMMENT ON TABLE device_profile_assignments IS
    'Назначения профилей: scope=DEVICE (на устройство) или GROUP (на узел дерева, наследуется поддеревом); priority — порядок (меньше = сильнее)';
COMMENT ON COLUMN device_profile_assignments.priority IS
    'Порядок применения внутри одного уровня: меньше = сильнее (0 — первый в списке панели)';
