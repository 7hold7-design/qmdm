-- Отключение (приостанов) скрытых приложений — флаг конфигурации (V59).
--
-- Контекст: setApplicationHidden (V57) убирает иконку и приложение из киоска, но НЕ останавливает
-- его процессы: Samsung Daily/Bixby/Samsung Free продолжают работать в фоне (батарея, трафик).
-- Флаг включает «отключить по-настоящему»: каждое приложение с отметкой «скрыть» дополнительно
-- приостанавливается через DevicePolicyManager.setPackagesSuspended (Device Owner, API 24+).
--
-- БЕЗОПАСНОСТЬ И СОВМЕСТИМОСТЬ: колонка NULLABLE, значение NULL/false = «только скрывать»,
-- то есть поведение всех существующих конфигураций и уже развёрнутых клиентов НЕ меняется.
-- Политика обратима на клиенте: снятие флага/отметки снимает приостанов (helper/AppSuspendManager).
-- Инвариант «никогда не приостанавливать критичные пакеты» (свой пакет, HOME-лаунчер, клавиатура,
-- SystemUI, GSF, установщик, Настройки, permission controller) обеспечивается на клиенте
-- (util/AppSuspendPolicy → AppHidePolicy.isProtected), а не схемой БД.
-- Тип взят явно (BOOLEAN): Hibernate работает с ddl-auto: validate и сверяет тип колонки.

ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS suspend_hidden_apps BOOLEAN;

COMMENT ON COLUMN configurations.suspend_hidden_apps IS
    'Отключать (setPackagesSuspended) приложения, отмеченные «скрыть». NULL/false — только скрывать';
