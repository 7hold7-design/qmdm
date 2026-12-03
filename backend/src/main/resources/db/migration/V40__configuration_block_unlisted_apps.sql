-- Запрет запуска приложений вне списка конфигурации (V40).
--
-- Контекст: конфигурация уже перечисляет приложения (configurations.applications), но их
-- запуск не ограничивался — вне киоска пользователь мог открыть любое приложение.
-- Новое поле включает на устройстве «монитор foreground-приложения» (собственный
-- accessibility-сервис): приложение, отсутствующее в списке, возвращает пользователя на
-- лаунчер. См. .clinerules/01-android-client.md §2.
--
-- БЕЗОПАСНОСТЬ: по умолчанию FALSE — поведение уже развёрнутых устройств не меняется.
-- Критичные пакеты (свой лаунчер, SystemUI, GSF, текущая клавиатура, HOME) не блокируются.
--
-- ОГРАНИЧЕНИЕ (осознанное): механизм реактивный — ОС не даёт «allowlist запуска» вне
-- lock task, поэтому приложение может мелькнуть на доли секунды. «Жёсткий» режим —
-- киоск (lock task + setLockTaskPackages), он уже ограничивает список приложений.

ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS block_unlisted_apps BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN configurations.block_unlisted_apps IS
    'Запретить запуск приложений вне configurations.applications (accessibility foreground-монитор). FALSE — не менять поведение';
