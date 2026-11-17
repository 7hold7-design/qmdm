-- Расширение application_versions: version_code, arch_type, checksum, file_size, is_deprecated
ALTER TABLE application_versions
    ADD COLUMN IF NOT EXISTS version_code   INTEGER,
    ADD COLUMN IF NOT EXISTS arch_type      VARCHAR(32) DEFAULT 'universal' NOT NULL,
    ADD COLUMN IF NOT EXISTS checksum       VARCHAR(128),
    ADD COLUMN IF NOT EXISTS file_size      BIGINT,
    ADD COLUMN IF NOT EXISTS is_deprecated  BOOLEAN DEFAULT FALSE NOT NULL;

-- Нормализация уже существующих записей
UPDATE application_versions SET arch_type     = 'universal' WHERE arch_type IS NULL;
UPDATE application_versions SET is_deprecated = FALSE       WHERE is_deprecated IS NULL;

-- Индекс под резолв версии для устройства
CREATE INDEX IF NOT EXISTS idx_app_ver_app_arch_created
    ON application_versions (application_id, arch_type, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_app_ver_deprecated
    ON application_versions (application_id, is_deprecated);
