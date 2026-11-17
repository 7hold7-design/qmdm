-- Артефакты удалённой поддержки (Спринт B, подэтап B3).
--
-- Контекст: MDM умел отправлять команды устройству, но «увидеть, что происходит на
-- экране» и «забрать файл с устройства» было нельзя. B3 закрывает пробел
-- (см. memory-bank/competitive-analysis.md §2/§5):
--   * SCREENSHOT  — снимок экрана. Только Android 11 (API 30) и выше: используется
--                   AccessibilityService.takeScreenshot(), который не требует диалога
--                   согласия у пользователя (в отличие от MediaProjection) и потому
--                   пригоден для киоска;
--   * PULLED_FILE — файл, выгруженный с устройства (только из белого списка каталогов).
--
-- ХРАНЕНИЕ ФАЙЛОВ. Сами файлы лежат в ОТДЕЛЬНОМ каталоге (/app/artifacts), который
-- недостижим через публичную раздачу /files/**: та отдаёт всё содержимое /app/uploads
-- без авторизации (WebConfig), поэтому класть туда скриншоты экранов нельзя.
-- Имя объекта на диске — случайный UUID (storage_key), ни один символ из пользовательского
-- ввода в путь не попадает, поэтому path traversal структурно невозможен.
--
-- ТОКЕН ВЫГРУЗКИ. Канал выгрузки бинарный, а HMAC-подпись контура устройств требует
-- прочитать тело как UTF-8-строку — бинарные данные через неё не пройдут. Поэтому
-- выгрузка идёт по одноразовому токену, и в БД хранится ТОЛЬКО его SHA-256
-- (upload_token_hash): таблица не должна превращаться в архив секретов
-- (.clinerules/04-security-mdm.md §7).

-- ================= Артефакты =================

CREATE TABLE IF NOT EXISTS device_artifacts (
    id                BIGSERIAL        PRIMARY KEY,
    device_id         VARCHAR(255)     NOT NULL,   -- devices.device_id (не UUID)
    kind              VARCHAR(16)      NOT NULL,   -- SCREENSHOT | PULLED_FILE
    status            VARCHAR(16)      NOT NULL DEFAULT 'PENDING', -- PENDING | READY | FAILED
    storage_key       VARCHAR(128),                -- имя объекта в хранилище (UUID)
    original_name     VARCHAR(255),                -- имя файла на устройстве (как пришло)
    mime              VARCHAR(128),
    size_bytes        BIGINT,
    sha256            VARCHAR(64),                 -- контрольная сумма СОДЕРЖИМОГО (hex)
    upload_token_hash VARCHAR(64),                 -- SHA-256 одноразового токена (не сам токен!)
    token_expires_at  TIMESTAMP,
    command_id        VARCHAR(255),                -- commands.id, если артефакт порождён командой
    created_by        VARCHAR(128),                -- кто запросил (логин; пароль не пишется)
    error_message     VARCHAR(512),
    created_at        TIMESTAMP        NOT NULL DEFAULT now(),
    uploaded_at       TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_device_artifacts_device  ON device_artifacts (device_id);
CREATE INDEX IF NOT EXISTS idx_device_artifacts_created ON device_artifacts (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_device_artifacts_status  ON device_artifacts (status);
-- Поиск по токену при выгрузке — единственный «горячий» путь по хешу.
CREATE INDEX IF NOT EXISTS idx_device_artifacts_token   ON device_artifacts (upload_token_hash);

COMMENT ON TABLE  device_artifacts IS 'Артефакты удалённой поддержки: снимки экрана и файлы, выгруженные с устройства';
COMMENT ON COLUMN device_artifacts.storage_key IS 'Имя объекта в хранилище (случайный UUID); путь из пользовательского ввода не строится';
COMMENT ON COLUMN device_artifacts.sha256 IS 'SHA-256 содержимого: устройство заявляет, сервер подтверждает при выгрузке';
COMMENT ON COLUMN device_artifacts.upload_token_hash IS 'SHA-256 одноразового токена выгрузки; сам токен в БД НЕ хранится';
COMMENT ON COLUMN device_artifacts.created_by IS 'Логин запросившего администратора (пароль/токен не пишутся)';

-- ================= Листинги файловых систем устройств =================
--
-- Ответ на команду LIST_FILES: снимок каталога. Хранится отдельно от артефактов,
-- потому что это не файл, а структурированный ответ (много мелких записей), и
-- удалять его ретеншеном артефактов не нужно — он «протухает» сам.

CREATE TABLE IF NOT EXISTS device_file_listings (
    id         BIGSERIAL        PRIMARY KEY,
    device_id  VARCHAR(255)     NOT NULL,   -- devices.device_id (не UUID)
    path       VARCHAR(1024),               -- каталог, который запросили
    entries    JSONB,                       -- [{name,path,directory,size,lastModified,readable}, ...]
    truncated  BOOLEAN          NOT NULL DEFAULT FALSE, -- обрезан ли список сервером/устройством
    command_id VARCHAR(255),
    created_at TIMESTAMP        NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_device_file_listings_device  ON device_file_listings (device_id);
CREATE INDEX IF NOT EXISTS idx_device_file_listings_created ON device_file_listings (created_at DESC);

COMMENT ON TABLE  device_file_listings IS 'Снимки каталогов с устройств (ответ на команду LIST_FILES)';
COMMENT ON COLUMN device_file_listings.entries IS 'Записи каталога (JSON); имена валидируются на сервере — данные устройства недоверенные';
COMMENT ON COLUMN device_file_listings.truncated IS 'TRUE, если список был обрезан по лимиту (UI обязан это показать)';

-- ================= Несекретные параметры артефактов =================
--
-- Каталог хранения и лимит размера файла здесь НЕ хранятся как секреты (их и нет) —
-- в БД только эксплуатационные параметры, меняемые из UI без пересборки образа.

INSERT INTO app_settings (key, value, description) VALUES
    ('artifacts.retention.days',
     '7',
     'Срок хранения артефактов удалённой поддержки (дни). 0 — не удалять автоматически'),
    ('artifacts.max.file.mb',
     '25',
     'Максимальный размер одного артефакта (МБ) — защита от залива хранилища и DoS')
ON CONFLICT (key) DO NOTHING;
