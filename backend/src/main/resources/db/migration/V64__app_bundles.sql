-- Пакеты приложений (Application Bundles) — V64.
--
-- ЧТО ЭТО. Пакет — именованный набор приложений каталога, который одним действием
-- применяется к одной или нескольким конфигурациям («назначить 5 приложений разом»).
-- Пакет — это ШАБЛОН СОСТАВА, а не профиль-переопределение: при применении сервер
-- разворачивает его элементы в обычные строки configuration_applications.
--
-- ЗАЧЕМ. Раньше состав из нескольких приложений приходилось собирать по одному
-- (страница «Приложения» → «Привязать к конфигурациям», по приложению за раз) либо
-- копировать всю конфигурацию. Пакет убирает и то, и другое.
--
-- ПРИОРИТЕТЫ. Пакет НЕ конфликтует с профилями устройств (V52): профиль меняет
-- отдельные поля поверх конфигурации, пакет наполняет её состав приложений.
--
-- СОВМЕСТИМОСТЬ. Контур устройства (/rest/**) НЕ меняется — клиент получает приложения
-- из конфигурации как раньше (push configUpdated после применения). Миграция аддитивна,
-- откат кода не требует отката схемы.
--
-- Типы колонок заданы ЯВНО (VARCHAR + длина): Hibernate работает с ddl-auto: validate
-- и сверяет тип колонки (инциденты V47/V48: CHAR vs varchar, missing column).

CREATE TABLE IF NOT EXISTS app_bundles (
    id          VARCHAR(255)  PRIMARY KEY,
    name        VARCHAR(255)  NOT NULL,
    description VARCHAR(1000),
    created_by  VARCHAR(255),
    created_at  TIMESTAMP WITHOUT TIME ZONE,
    updated_at  TIMESTAMP WITHOUT TIME ZONE
);

-- Имя пакета уникально без учёта регистра (как у профилей устройств и узлов дерева групп —
-- функциональный индекс).
CREATE UNIQUE INDEX IF NOT EXISTS ux_app_bundles_name ON app_bundles (lower(name));

CREATE TABLE IF NOT EXISTS app_bundle_items (
    id             BIGSERIAL     PRIMARY KEY,
    bundle_id      VARCHAR(255)  NOT NULL REFERENCES app_bundles (id) ON DELETE CASCADE,
    application_id VARCHAR(255)  NOT NULL REFERENCES applications (id),
    -- Версия приложения: NULL — «авто (последняя под arch)», как в configuration_applications.
    version_id     BIGINT        REFERENCES application_versions (id),
    remove         BOOLEAN       NOT NULL DEFAULT FALSE,
    show_icon      BOOLEAN       NOT NULL DEFAULT TRUE,
    sort_order     INTEGER       NOT NULL DEFAULT 0,
    keycode        INTEGER       NOT NULL DEFAULT 0,
    bottom         BOOLEAN       NOT NULL DEFAULT FALSE,
    longtap        BOOLEAN       NOT NULL DEFAULT FALSE,
    hidden         BOOLEAN       NOT NULL DEFAULT FALSE,
    icon_text      VARCHAR(255),
    icon_url       VARCHAR(1024),
    -- Одно приложение входит в пакет не более одного раза (состав — множество).
    CONSTRAINT ux_app_bundle_items_app UNIQUE (bundle_id, application_id)
);

CREATE INDEX IF NOT EXISTS ix_app_bundle_items_bundle
    ON app_bundle_items (bundle_id);
