-- Настройки приложения в конфигурации: запуск после установки, запуск при загрузке,
-- свой ярлык (название + картинка) — V51.
--
-- Контекст: раньше run_after_install/run_at_boot/show_icon задавались в КАТАЛОГЕ приложений
-- (applications.*) и были общими для всего сервера, а название/картинку ярлыка настроить было
-- нельзя вовсе (сервер всегда отдавал device-конфигурации icon = null, iconText = null).
-- Один и тот же APK используется в разных конфигурациях (разные парки), поэтому настройка
-- принадлежит СВЯЗИ «конфигурация ↔ приложение». См. memory-bank/plan-app-shortcut-per-config.md,
-- memory-bank/adr-020-app-shortcut-per-config.md.
--
-- БЕЗОПАСНОСТЬ И СОВМЕСТИМОСТЬ: колонки NULLABLE, значение NULL = «не задано».
--   * run_after_install / run_at_boot: NULL ⇒ клиент получает значение из каталога (как раньше),
--     то есть поведение уже развёрнутых устройств НЕ меняется;
--   * icon_text / icon_url: NULL ⇒ системное название/иконка (значения каталога НЕ подставляются,
--     иначе у развёрнутых устройств молча изменился бы вид ярлыков).
-- Типы взяты явно (VARCHAR + длина): Hibernate работает с ddl-auto: validate и сверяет тип колонки.

ALTER TABLE configuration_applications
    ADD COLUMN IF NOT EXISTS run_after_install BOOLEAN,
    ADD COLUMN IF NOT EXISTS run_at_boot       BOOLEAN,
    ADD COLUMN IF NOT EXISTS icon_text         VARCHAR(255),
    ADD COLUMN IF NOT EXISTS icon_url          VARCHAR(1024);

COMMENT ON COLUMN configuration_applications.run_after_install IS
    'Запускать приложение сразу после установки. NULL — взять значение каталога (applications.run_after_install)';
COMMENT ON COLUMN configuration_applications.run_at_boot IS
    'Запускать приложение после загрузки устройства. NULL — взять значение каталога (applications.run_at_boot)';
COMMENT ON COLUMN configuration_applications.icon_text IS
    'Своё название ярлыка на устройстве. NULL — системное название приложения';
COMMENT ON COLUMN configuration_applications.icon_url IS
    'Своя картинка ярлыка (http/https URL). NULL — системная иконка приложения';
