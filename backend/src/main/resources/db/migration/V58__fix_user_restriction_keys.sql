-- Приведение ключей ограничений к строкам платформы (V58).
--
-- КОНТЕКСТ (дефект 2026-12-19). Каталог панели «Ограничения устройства (Android)»
-- (RestrictionCatalog) хранит СТРОКОВЫЕ имена UserManager.DISALLOW_*. Три значения были написаны
-- «по памяти» и не совпадали ни одной константе платформы, поэтому на устройстве ограничение
-- НЕ включалось (платформа проверяет ограничения по строке — «похожее» имя молча ничего не делает):
--     no_config_private_dns -> disallow_config_private_dns   (DISALLOW_CONFIG_PRIVATE_DNS, API 29+)
--     no_apps_control       -> no_control_apps               (DISALLOW_APPS_CONTROL,       API 21+)
--     no_camera             -> disallow_camera_toggle         (DISALLOW_CAMERA_TOGGLE,      API 30+)
-- Доказательства: javap по android.jar (API 28/29/31/33/36) и строки framework.jar/services.jar
-- устройства RF8N90KMN9J (API 31); разбор — memory-bank/plan-samsung-debloat.md §10.
--
-- ЗАЧЕМ МИГРАЦИЯ. В уже сохранённых данных могут лежать старые токены: панель показывала галочку,
-- а ограничение на устройстве не работало. Переносим их в канонические значения — иначе дефект
-- остался бы у существующих конфигураций и переопределений в профилях устройств.
--
-- БЕЗОПАСНОСТЬ. Только данные, без DDL. Идемпотентно (повторный прогон ничего не меняет).
-- Замена выполняется лишь в строках, где встречается хотя бы один старый токен; сами токены
-- уникальны (не являются подстрокой других ключей каталога), поэтому корректные значения не
-- портятся. Значения ограничений секретами не являются, в лог ничего не выводится.

-- 1) Ограничения конфигураций (configurations.restrictions — CSV-строка).
UPDATE configurations
SET restrictions = replace(replace(replace(restrictions,
        'no_config_private_dns', 'disallow_config_private_dns'),
        'no_apps_control',       'no_control_apps'),
        'no_camera',             'disallow_camera_toggle')
WHERE restrictions IS NOT NULL
  AND (restrictions LIKE '%no_config_private_dns%'
    OR restrictions LIKE '%no_apps_control%'
    OR restrictions LIKE '%no_camera%');

-- 2) Переопределение «restrictions» в профилях устройств (device_profile_settings, V52).
UPDATE device_profile_settings
SET value = replace(replace(replace(value,
        'no_config_private_dns', 'disallow_config_private_dns'),
        'no_apps_control',       'no_control_apps'),
        'no_camera',             'disallow_camera_toggle')
WHERE field_key = 'restrictions'
  AND value IS NOT NULL
  AND (value LIKE '%no_config_private_dns%'
    OR value LIKE '%no_apps_control%'
    OR value LIKE '%no_camera%');
