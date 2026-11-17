-- V5__add_hmdm_support.sql

-- Добавление недостающих колонок в configurations
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS icon_size VARCHAR(10);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS desktop_header VARCHAR(50);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS use_default_design_settings BOOLEAN DEFAULT TRUE;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS mainappid INTEGER;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS event_receiving_component VARCHAR(255);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS qr_code_key VARCHAR(32);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS content_app_id INTEGER;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS autoupdate BOOLEAN DEFAULT FALSE;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS lock_status_bar BOOLEAN DEFAULT FALSE; -- уже есть, но IF NOT EXISTS пропустит
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS system_update_type INTEGER DEFAULT 0;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS system_update_from VARCHAR(5);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS system_update_to VARCHAR(5);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS push_options VARCHAR(50);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS keepalive_time INTEGER DEFAULT 300;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS run_default_launcher BOOLEAN DEFAULT FALSE;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS permissive BOOLEAN DEFAULT FALSE;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS kiosk_exit BOOLEAN DEFAULT FALSE;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS background_color VARCHAR(7);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS text_color VARCHAR(7);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS background_image_url TEXT;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS mobile_data BOOLEAN;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS kiosk_mode BOOLEAN;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS customer_id INTEGER;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS type INTEGER;

-- Установка значений по умолчанию для существующих записей (если колонки уже были, но NULL)
UPDATE configurations SET permissive = false WHERE permissive IS NULL;
UPDATE configurations SET kiosk_exit = false WHERE kiosk_exit IS NULL;
UPDATE configurations SET run_default_launcher = false WHERE run_default_launcher IS NULL;
UPDATE configurations SET lock_status_bar = false WHERE lock_status_bar IS NULL;
UPDATE configurations SET autoupdate = false WHERE autoupdate IS NULL;
-- и т.д. для всех BOOLEAN колонок, которые могут быть NULL

-- Добавление недостающих колонок в applications
ALTER TABLE applications ADD COLUMN IF NOT EXISTS show_icon BOOLEAN DEFAULT TRUE;
ALTER TABLE applications ADD COLUMN IF NOT EXISTS customer_id INTEGER;
ALTER TABLE applications ADD COLUMN IF NOT EXISTS run_after_install BOOLEAN DEFAULT FALSE;
ALTER TABLE applications ADD COLUMN IF NOT EXISTS latest_version BIGINT;

-- application_versions уже создана в V4, поэтому не пересоздаём, а только вставляем данные

-- Вставка базовых приложений (если отсутствуют)
INSERT INTO applications (id, package_name, name, show_icon, system_app, run_after_install, created_at, updated_at)
VALUES 
    ('1', 'com.android.systemui', 'System UI', false, true, false, NOW(), NOW()),
    ('2', 'com.android.bluetooth', 'Bluetooth Service', false, true, false, NOW(), NOW()),
    ('46', 'com.hmdm.launcher', 'Headwind MDM', false, false, false, NOW(), NOW())
ON CONFLICT (id) DO NOTHING;

-- Вставка версий приложений
INSERT INTO application_versions (application_id, version, url)
SELECT '1', '0', NULL WHERE NOT EXISTS (SELECT 1 FROM application_versions WHERE application_id = '1');
INSERT INTO application_versions (application_id, version, url)
SELECT '2', '0', NULL WHERE NOT EXISTS (SELECT 1 FROM application_versions WHERE application_id = '2');
INSERT INTO application_versions (application_id, version, url)
SELECT '46', '_HMDM_VERSION_', 'https://h-mdm.com/files/_HMDM_APK_' WHERE NOT EXISTS (SELECT 1 FROM application_versions WHERE application_id = '46');

-- Обновляем latest_version для приложений (опционально)
UPDATE applications SET latest_version = (SELECT id FROM application_versions WHERE application_id = '1') WHERE id = '1' AND latest_version IS NULL;
UPDATE applications SET latest_version = (SELECT id FROM application_versions WHERE application_id = '2') WHERE id = '2' AND latest_version IS NULL;
UPDATE applications SET latest_version = (SELECT id FROM application_versions WHERE application_id = '46') WHERE id = '46' AND latest_version IS NULL;

-- Создание тестовой конфигурации (если её нет)
INSERT INTO configurations (
    id, name, description, password, background_color, text_color, background_image_url,
    icon_size, desktop_header, use_default_design_settings, customer_id,
    gps, bluetooth, wifi, mobile_data,
    kiosk_mode, mainappid, event_receiving_component, qr_code_key, content_app_id,
    lock_status_bar, system_update_type, push_options, keepalive_time,
    run_default_launcher, permissive, kiosk_exit,
    created_at, updated_at
)
SELECT 
    '00000000-0000-0000-0000-000000000001', 'Managed Launcher', 'Displays a set of application icons',
    '25D55AD283AA400AF464C76D713C07AD', '#FFFFFF', '#000000', NULL,
    '140', 'NO_HEADER', true, 1,
    true, false, true, true,
    false, 46, 'com.hmdm.launcher.AdminReceiver', '6fb9c8dc81483173a0c0e9f8b2e46be1', NULL,
    false, 0, 'mqttAlarm', 300,
    NULL, NULL, true,
    NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM configurations WHERE id = '00000000-0000-0000-0000-000000000001');

-- Связываем приложение с конфигурацией
INSERT INTO configuration_applications (configuration_id, application_id, sort_order)
SELECT '00000000-0000-0000-0000-000000000001', '46', 1
WHERE NOT EXISTS (SELECT 1 FROM configuration_applications WHERE configuration_id = '00000000-0000-0000-0000-000000000001' AND application_id = '46');

-- Обновляем или создаём устройство test2 с привязкой к конфигурации
UPDATE devices 
SET configuration_id = '00000000-0000-0000-0000-000000000001' 
WHERE device_id = 'test2';

INSERT INTO devices (id, device_id, name, model, manufacturer, android_version, api_level, status, last_seen, enrolled_at, configuration_id, created_at, updated_at)
SELECT 
    gen_random_uuid()::VARCHAR, 
    'test2', 
    'Test Device', 
    'Unknown', 
    'Unknown', 
    '0', 
    0, 
    'ACTIVE', 
    NOW(), 
    NOW(), 
    '00000000-0000-0000-0000-000000000001', 
    NOW(), 
    NOW()
WHERE NOT EXISTS (SELECT 1 FROM devices WHERE device_id = 'test2');
