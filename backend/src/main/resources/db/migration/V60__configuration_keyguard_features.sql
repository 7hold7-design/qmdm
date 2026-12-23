-- Ограничения экрана блокировки (V60): CSV имён каталога KeyguardFeatureCatalog.
--
-- Контекст: у киоска есть свой LockActivity, но СИСТЕМНЫЙ экран блокировки (кнопка питания)
-- остаётся доступным и на нём живут функции, которые киоск не контролирует: камера, содержимое
-- уведомлений, виджеты, Smart Lock, биометрия. Device Owner выключает их одним API —
-- DevicePolicyManager.setKeyguardDisabledFeatures(admin, mask).
--
-- Значения масок и уровни minApi взяты из первоисточников (javap -constants по android.jar +
-- platforms/android-36/data/api-versions.xml), каталог курирован: KEYGUARD_DISABLE_REMOTE_INPUT
-- (deprecated с API 33), *_FEATURES_ALL (вайлдкард) и *_FEATURES_NONE («снять всё» = пустой набор)
-- в каталог не входят.
--
-- БЕЗОПАСНОСТЬ И СОВМЕСТИМОСТЬ: колонка NULLABLE, NULL = «не вмешиваться» — поведение уже
-- развёрнутых конфигураций и старых APK не меняется. Политика обратима: пустой набор даёт маску 0
-- (KEYGUARD_DISABLE_FEATURES_NONE). Тип задан явно (VARCHAR) под ddl-auto: validate.

ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS keyguard_disabled_features VARCHAR(512);

COMMENT ON COLUMN configurations.keyguard_disabled_features IS
    'CSV имён ограничений экрана блокировки (каталог KeyguardFeatureCatalog). NULL = не вмешиваться';
