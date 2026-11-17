-- Таблица версий приложений (создаётся первой, чтобы можно было ссылаться)
CREATE TABLE IF NOT EXISTS application_versions (
    id BIGSERIAL PRIMARY KEY,
    application_id VARCHAR(255) NOT NULL,
    version VARCHAR(50) NOT NULL,
    url TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
-- Добавляем внешний ключ после создания application_versions, но applications пока нет,
-- так что пока без FK, добавим позже.

-- Таблица конфигураций
CREATE TABLE IF NOT EXISTS configurations (
    id VARCHAR(255) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    background_color VARCHAR(7),
    text_color VARCHAR(7),
    background_image_url TEXT,
    password VARCHAR(255),
    phone VARCHAR(50),
    imei VARCHAR(50),
    icon_size VARCHAR(10),
    title VARCHAR(50),
    display_status BOOLEAN,
    gps BOOLEAN,
    bluetooth BOOLEAN,
    wifi BOOLEAN,
    mobile_data BOOLEAN,
    kiosk_mode BOOLEAN,
    main_app VARCHAR(255),
    lock_status_bar BOOLEAN,
    system_update_type INTEGER,
    system_update_from VARCHAR(50),
    system_update_to VARCHAR(50),
    schedule_app_update BOOLEAN,
    app_update_from VARCHAR(50),
    app_update_to VARCHAR(50),
    download_updates VARCHAR(20),
    factory_reset BOOLEAN,
    reboot BOOLEAN,
    lock BOOLEAN,
    lock_message TEXT,
    password_reset VARCHAR(20),
    push_options VARCHAR(20),
    keepalive_time INTEGER,
    request_updates VARCHAR(20),
    disable_location BOOLEAN,
    app_permissions VARCHAR(20),
    usb_storage BOOLEAN,
    auto_brightness BOOLEAN,
    brightness INTEGER,
    manage_timeout BOOLEAN,
    timeout INTEGER,
    lock_volume BOOLEAN,
    manage_volume BOOLEAN,
    volume INTEGER,
    password_mode VARCHAR(20),
    time_zone VARCHAR(50),
    allowed_classes TEXT,
    orientation INTEGER,
    kiosk_home BOOLEAN,
    kiosk_recents BOOLEAN,
    kiosk_notifications BOOLEAN,
    kiosk_system_info BOOLEAN,
    kiosk_keyguard BOOLEAN,
    kiosk_lock_buttons BOOLEAN,
    kiosk_screen_on BOOLEAN,
    restrictions TEXT,
    custom1 VARCHAR(255),
    custom2 VARCHAR(255),
    custom3 VARCHAR(255),
    run_default_launcher BOOLEAN,
    new_server_url TEXT,
    lock_safe_settings BOOLEAN,
    permissive BOOLEAN,
    kiosk_exit BOOLEAN,
    disable_screenshots BOOLEAN,
    autostart_foreground BOOLEAN,
    show_wifi BOOLEAN,
    app_name VARCHAR(255),
    vendor VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

-- Добавляем поле configuration_id в таблицу devices
ALTER TABLE devices ADD COLUMN IF NOT EXISTS configuration_id VARCHAR(255);
ALTER TABLE devices ADD FOREIGN KEY (configuration_id) REFERENCES configurations(id) ON DELETE SET NULL;

-- Таблица приложений для конфигураций (связь многие-ко-многим)
CREATE TABLE IF NOT EXISTS configuration_applications (
    id BIGSERIAL PRIMARY KEY,
    configuration_id VARCHAR(255) NOT NULL,
    application_id VARCHAR(255) NOT NULL,
    application_version_id BIGINT,
    remove BOOLEAN DEFAULT FALSE,
    show_icon BOOLEAN DEFAULT TRUE,
    sort_order INTEGER,
    keycode INTEGER,
    bottom BOOLEAN NOT NULL DEFAULT FALSE,
    longtap BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (configuration_id) REFERENCES configurations(id) ON DELETE CASCADE,
    FOREIGN KEY (application_id) REFERENCES applications(id) ON DELETE CASCADE,
    FOREIGN KEY (application_version_id) REFERENCES application_versions(id) ON DELETE SET NULL
);

-- Таблица файлов для конфигураций
CREATE TABLE IF NOT EXISTS configuration_files (
    id BIGSERIAL PRIMARY KEY,
    configuration_id VARCHAR(255) NOT NULL,
    device_path TEXT NOT NULL,
    file_path TEXT,
    external_url TEXT,
    remove BOOLEAN DEFAULT FALSE,
    checksum TEXT,
    last_update BIGINT,
    FOREIGN KEY (configuration_id) REFERENCES configurations(id) ON DELETE CASCADE
);

-- Таблица настроек приложений для конфигураций (значения по умолчанию)
CREATE TABLE IF NOT EXISTS configuration_application_settings (
    id BIGSERIAL PRIMARY KEY,
    configuration_id VARCHAR(255) NOT NULL,
    application_pkg VARCHAR(255) NOT NULL,
    setting_name VARCHAR(255) NOT NULL,
    setting_type INTEGER NOT NULL,
    setting_value TEXT,
    readonly BOOLEAN DEFAULT FALSE,
    last_update BIGINT,
    FOREIGN KEY (configuration_id) REFERENCES configurations(id) ON DELETE CASCADE
);

-- Таблица действий (actions) для конфигураций
CREATE TABLE IF NOT EXISTS configuration_actions (
    id BIGSERIAL PRIMARY KEY,
    configuration_id VARCHAR(255) NOT NULL,
    action VARCHAR(255),
    categories VARCHAR(255),
    package_id VARCHAR(255),
    activity VARCHAR(255),
    schemes VARCHAR(255),
    hosts VARCHAR(255),
    mime_types VARCHAR(255),
    FOREIGN KEY (configuration_id) REFERENCES configurations(id) ON DELETE CASCADE
);
