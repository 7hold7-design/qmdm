-- Сессии удалённого управления экрана (Спринт B, веха G10).
--
-- Контекст: B3 дал удалённую поддержку «по запросу» — тихий снимок экрана и файловые
-- операции (см. V28). G10 добавляет ИНТЕРАКТИВНУЮ сессию: администратор видит экран
-- устройства «живьём» и управляет им (тап/свайп/текст). Разбор решений, включая причины
-- отказа от WebRTC/Janus и от MediaProjection — memory-bank/adr-004-remote-control-transport.md.
--
-- ПОЧЕМУ ОТДЕЛЬНАЯ ТАБЛИЦА, А НЕ device_artifacts.
-- Артефакт — это «одноразовый результат» (получен файл → запись закрыта). Сессия — это
-- ДЛИТЕЛЬНОСТЬ: у неё есть статус (ожидает/активна/закрыта), причина закрытия, счётчик
-- кадров и время старта. Объединять их в одну таблицу значило бы держать половину
-- колонок всегда пустыми и не иметь возможности ответить на вопрос «сколько сессий было
-- и почему закрылись» — а это вопрос безопасности, а не удобства.
--
-- СЕКРЕТОВ В ТАБЛИЦЕ НЕТ.
-- Токен сессии (sessionToken) в БД НЕ хранится: сохраняется только его SHA-256
-- (token_hash), как и у токена выгрузки артефактов. Таблица не должна становиться
-- архивом ключей (.clinerules/04-security-mdm.md §7).
-- КАДРЫ НЕ ХРАНЯТСЯ. В live-режиме кадры идут только через соединение и не сохраняются:
-- в колонке frames_sent лежит АГРЕГАТ (счётчик), а не содержимое экрана. Иначе таблица
-- превратилась бы в склад снимков рабочих мест.

CREATE TABLE IF NOT EXISTS remote_sessions (
    id            BIGSERIAL        PRIMARY KEY,
    device_id     VARCHAR(255)     NOT NULL,   -- devices.device_id (не UUID)
    requested_by  VARCHAR(128),                -- логин администратора (пароль не пишется)
    status        VARCHAR(16)      NOT NULL DEFAULT 'PENDING', -- PENDING | ACTIVE | CLOSED | FAILED
    close_reason  VARCHAR(32),                 -- STOP | TTL | HEARTBEAT | ERROR | USER
    -- Хеш одноразового токена сессии (сам токен не хранится).
    token_hash    VARCHAR(64),
    -- Параметры сессии на момент старта: политика может измениться, а разбирать инцидент
    -- нужно по тем условиям, в которых сессия шла.
    fps           INTEGER,
    max_width     INTEGER,
    ttl_seconds   INTEGER,
    -- Агрегат: сколько кадров отправлено (не содержимое!). NULL до старта.
    frames_sent   BIGINT,
    -- Инъекция разрешена только роли-администратору; фиксируем это в записи, чтобы
    -- по журналу было видно, мог ли запросивший УПРАВЛЯТЬ, а не только смотреть.
    injection_allowed BOOLEAN     NOT NULL DEFAULT FALSE,
    error_message VARCHAR(512),
    created_at    TIMESTAMP        NOT NULL DEFAULT now(),
    started_at    TIMESTAMP,
    closed_at     TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_remote_sessions_device  ON remote_sessions (device_id);
CREATE INDEX IF NOT EXISTS idx_remote_sessions_created ON remote_sessions (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_remote_sessions_status  ON remote_sessions (status);
-- Поиск по токену при подключении — единственный «горячий» путь по хешу.
CREATE INDEX IF NOT EXISTS idx_remote_sessions_token   ON remote_sessions (token_hash);
-- Поиск «есть ли активная сессия на устройстве» (запрет второй одновременной сессии).
CREATE INDEX IF NOT EXISTS idx_remote_sessions_device_status ON remote_sessions (device_id, status);

COMMENT ON TABLE  remote_sessions IS 'Сессии удалённого управления экрана (G10): видимая пользователю интерактивная сессия';
COMMENT ON COLUMN remote_sessions.token_hash IS 'SHA-256 одноразового токена сессии; сам токен в БД НЕ хранится';
COMMENT ON COLUMN remote_sessions.frames_sent IS 'АГРЕГАТ: число отправленных кадров. Сами кадры не сохраняются (live-режим)';
COMMENT ON COLUMN remote_sessions.injection_allowed IS 'Разрешено ли управление (инъекция). Только ROLE_ADMIN; просмотр — без инъекции';
COMMENT ON COLUMN remote_sessions.close_reason IS 'Причина закрытия: STOP (админ), TTL (истёк срок), HEARTBEAT (пропал отклик), ERROR (сбой)';
COMMENT ON COLUMN remote_sessions.requested_by IS 'Логин администратора, запросившего сессию (пароль/токен не пишутся)';

-- ================= Несекретные параметры сессии =================
--
-- Параметры задаются в БД (app_settings), поэтому меняются из UI без пересборки образа —
-- тот же приём, что для карт (V24) и артефактов (V28).
-- Значения по умолчанию обоснованы замером на RF8N90KMN9J (см. adr-004 §«Спайк G10.0»):
-- платформенный rate-limit takeScreenshot требует паузы ~250–300 мс, поэтому 3 fps —
-- предельная безопасная частота, а не «на глаз».

INSERT INTO app_settings (key, value, description) VALUES
    ('remote.session.ttl.seconds',
     '600',
     'Максимальная длительность сессии удалённого управления (секунды). Страховка от «вечной» сессии'),
    ('remote.session.fps',
     '3',
     'Скорость передачи кадров (кадров/с). Ограничена платформенным rate-limit takeScreenshot (~250–300 мс)'),
    ('remote.session.max.width',
     '854',
     'Максимальная ширина кадра (px). 854 ≈ 480p: кадр ~25–37 КБ и ~0.6–0.9 Мбит/с при 3 fps'),
    ('remote.session.retention.days',
     '30',
     'Срок хранения записей о сессиях (дни). 0 — не удалять. Хранить долго: это журнал доступа к экрану')
ON CONFLICT (key) DO NOTHING;
