-- Refresh-токены панели (продление сессии без повторного ввода пароля).
--
-- Контекст: access-токен (JWT) живёт 24 часа. Если администратор держит панель открытой
-- дольше, токен истекает: панель получала 500/403 вместо 401 и «тихо» переставала грузить
-- данные, без уведомления о необходимости перелогиниться. Refresh-токен решает эту задачу:
-- short-lived access + долгоживущий refresh, который продлевает сессию прозрачно.
--
-- ПОЧЕМУ ОПАКОВЫЙ ТОКЕН, А НЕ ЕЩЁ ОДИН JWT.
-- Refresh-токен обязан ОТЗЫВАТЬСЯ (logout, повторное использование, инцидент). JWT по природе
-- stateless — отозвать его нельзя, пока он не истёк. Поэтому refresh — это случайная строка,
-- состояние которой (отзыв, ротация) живёт в БД.
--
-- СЕКРЕТОВ В ТАБЛИЦЕ НЕТ.
-- Сам токен НЕ хранится — только его SHA-256 (token_hash), как у токена сессии (V29) и
-- токена выгрузки артефактов (V28). Сравнение — constant-time на стороне сервиса
-- (.clinerules/04-security-mdm.md §5.4, §7). Таблица не должна становиться архивом ключей.

CREATE TABLE IF NOT EXISTS refresh_tokens (
    id              BIGSERIAL     PRIMARY KEY,
    -- users.id — VARCHAR(255) (см. V3). При удалении пользователя токены уходят каскадом.
    user_id         VARCHAR(255)  NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- SHA-256 hex предъявленного токена; сам токен не хранится.
    token_hash      VARCHAR(64)   NOT NULL,
    created_at      TIMESTAMP     NOT NULL DEFAULT now(),
    expires_at      TIMESTAMP     NOT NULL,
    -- Отзыв: logout, ротация (старый помечается отозванным) или инцидент повторного использования.
    revoked_at      TIMESTAMP,
    -- Цепочка ротации: id токена, которым заменён этот (для разбора инцидента «кто заменил кого»).
    replaced_by_id  BIGINT        REFERENCES refresh_tokens(id) ON DELETE SET NULL,
    last_used_at    TIMESTAMP
);

-- Уникальность хеша: один и тот же токен не может существовать дважды.
CREATE UNIQUE INDEX IF NOT EXISTS uq_refresh_tokens_hash ON refresh_tokens (token_hash);
-- Поиск активных токенов пользователя (отзыв всех сессий, logout-all, диагностика).
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user   ON refresh_tokens (user_id);
-- Ретеншен: выборка просроченных/отозванных записей.
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_expiry ON refresh_tokens (expires_at);

COMMENT ON TABLE  refresh_tokens IS 'Refresh-токены панели: продление сессии без повторного пароля. Опаковые, отзываемые, с ротацией';
COMMENT ON COLUMN refresh_tokens.token_hash IS 'SHA-256 hex предъявленного токена; сам токен в БД НЕ хранится';
COMMENT ON COLUMN refresh_tokens.revoked_at IS 'Момент отзыва (logout, ротация или инцидент повторного использования)';
COMMENT ON COLUMN refresh_tokens.replaced_by_id IS 'id токена, которым заменён этот (цепочка ротации)';
COMMENT ON COLUMN refresh_tokens.last_used_at IS 'Когда токен последний раз использовался для продления';

-- ================= Несекретные параметры сессии =================
-- Сроки задаются в БД (app_settings), меняются из UI без пересборки — тот же приём,
-- что для карт (V24), артефактов (V28), сессий (V29).
-- Дефолты: access — 15 минут (короткое окно компрометации JWT не отзывается), refresh — 30 дней.
INSERT INTO app_settings (key, value, description) VALUES
    ('retention.refresh.token.days',
     '30',
     'Срок хранения отозванных/просроченных refresh-токенов (дни). 0 — не удалять')
ON CONFLICT (key) DO NOTHING;
