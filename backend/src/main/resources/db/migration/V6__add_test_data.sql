-- V6__add_test_data.sql
-- Добавляем тестовые настройки приложений для конфигурации
INSERT INTO configuration_application_settings (
    configuration_id, application_pkg, setting_name, setting_type, setting_value, readonly, last_update
)
SELECT 
    '00000000-0000-0000-0000-000000000001',
    'com.hmdm.launcher',
    'location_update_time',
    1,
    '1',
    false,
    1721801882149
WHERE NOT EXISTS (
    SELECT 1 FROM configuration_application_settings 
    WHERE configuration_id = '00000000-0000-0000-0000-000000000001' 
      AND application_pkg = 'com.hmdm.launcher' 
      AND setting_name = 'location_update_time'
);

-- Добавляем тестовые приложения (если их нет)
-- Chrome
INSERT INTO applications (id, package_name, name, system_app, show_icon, version, version_code, apk_url, created_at, updated_at)
SELECT '9', 'com.android.chrome', 'Chrome Browser', true, true, '0', 0, NULL, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM applications WHERE id = '9');

-- ntfy
INSERT INTO applications (id, package_name, name, system_app, show_icon, version, version_code, apk_url, created_at, updated_at)
SELECT '100', 'io.heckel.ntfy', 'ntfy', false, true, '1.16.0', 32, 'https://hmdm.qrity.kz/files/app-fdroid-release.apk', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM applications WHERE id = '100');

-- Element
INSERT INTO applications (id, package_name, name, system_app, show_icon, version, version_code, apk_url, created_at, updated_at)
SELECT '101', 'im.vector.app', 'Element', false, true, '1.6.20-dev', 218103630, 'https://hmdm.qrity.kz/files/vector-fdroid-universal-release.apk', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM applications WHERE id = '101');

-- Certex VPN
INSERT INTO applications (id, package_name, name, system_app, show_icon, version, version_code, apk_url, created_at, updated_at)
SELECT '102', 'kz.gamma.certexvpn', 'Certex VPN', false, true, '1.24', 5, 'https://hmdm.qrity.kz/files/Certex_VPN_1.24-5_kz.gamma.certexvpnlatest.apk', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM applications WHERE id = '102');

-- Связываем приложения с конфигурацией
INSERT INTO configuration_applications (configuration_id, application_id, sort_order)
SELECT '00000000-0000-0000-0000-000000000001', id, 1
FROM applications 
WHERE id IN ('9', '100', '101', '102')
AND NOT EXISTS (
    SELECT 1 FROM configuration_applications 
    WHERE configuration_id = '00000000-0000-0000-0000-000000000001' 
    AND application_id = applications.id
);

-- Устанавливаем icon_size как строку (140)
UPDATE configurations SET icon_size = '140' WHERE id = '00000000-0000-0000-0000-000000000001' AND icon_size IS NULL;

-- Устанавливаем title
UPDATE configurations SET title = 'none' WHERE id = '00000000-0000-0000-0000-000000000001' AND title IS NULL;
UPDATE devices SET version = 0 WHERE version IS NULL;
-- Добавляем столбец info
ALTER TABLE devices ADD COLUMN IF NOT EXISTS info JSONB;
