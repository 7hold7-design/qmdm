-- Настройка точек доступа (APN) в конфигурации (Спринт C, G9-сеть).
--
-- Контекст: MDM управляет мобильными данными (configurations.mobile_data), но самой
-- точки доступа (APN) в панели не было — при операторских SIP/MMS-профилях и
-- корпоративных APN устройство приходилось настраивать вручную.
--
-- Механизм на устройстве: Device Owner API `DevicePolicyManager.addOverrideApn` /
-- `updateOverrideApn` / `removeOverrideApn` + `setOverrideApnsEnabled` (public API 28+).
-- APN применяется как «управляемый» (override), виден в системных настройках и
-- переживает перезагрузку. Контент-провайдер (`content://telephony/carriers`) для
-- обычного приложения недоступен (`WRITE_APN_SETTINGS` — signature|privileged).
--
-- ГРАНИЦЫ (осознанные, .clinerules/04-security-mdm.md §1.2):
--   * `password` — УЧЁТНЫЕ ДАННЫЕ операторской авторизации APN. В БД хранится так же,
--      как `configurations.wifi_password` (принятый в проекте паттерн доставки настроек),
--      но НИКОГДА не попадает в логи (ни сервера, ни устройства).
--   * Включение override APN может привести к потере мобильной связи (аналог
--      VPN-lockdown) — поэтому тумблер `apn_override_enabled` по умолчанию FALSE,
--      а панель предупреждает администратора.
--
-- Схема: список APN (дочерняя таблица, полная замена при сохранении — как
-- `configuration_files` / `configuration_actions`) + флаг включения на конфигурации.

CREATE TABLE IF NOT EXISTS configuration_apns (
    id                   BIGSERIAL    PRIMARY KEY,
    configuration_id     VARCHAR(255) NOT NULL,
    entry_name           VARCHAR(255),                  -- отображаемое имя (ApnSetting.entryName)
    apn                  VARCHAR(255),                  -- точка доступа (ApnSetting.apn)
    mcc                  VARCHAR(3),                     -- код страны оператора; с mnc образует operatorNumeric
    mnc                  VARCHAR(3),                     -- код сети оператора
    auth_type            INTEGER      NOT NULL DEFAULT 0,   -- 0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP
    user_name            VARCHAR(255),                  -- имя пользователя APN (ApnSetting.user)
    password             VARCHAR(255),                  -- пароль APN — УЧЁТНЫЕ ДАННЫЕ (не логировать)
    proxy_host           VARCHAR(255),                  -- HTTP-прокси APN
    proxy_port           INTEGER,
    mmsc                 VARCHAR(512),                  -- MMSC URL
    mms_proxy_host       VARCHAR(255),                  -- MMS-прокси
    mms_proxy_port       INTEGER,
    apn_types            INTEGER      NOT NULL DEFAULT 1,   -- битовая маска TelephonyManager.TYPE_* (1 = default)
    protocol             INTEGER      NOT NULL DEFAULT 0,   -- 0 IP, 1 IPV6, 2 IPV4V6
    roaming_protocol     INTEGER      NOT NULL DEFAULT 0,
    network_type_bitmask INTEGER,                        -- битовая маска NETWORK_TYPE_* (NULL = все)
    carrier_enabled      BOOLEAN      NOT NULL DEFAULT TRUE,
    mtu_v4               INTEGER,                        -- только API 33+ (Android 13)
    mtu_v6               INTEGER,                        -- только API 33+ (Android 13)
    last_update          BIGINT,
    CONSTRAINT fk_config_apn_config FOREIGN KEY (configuration_id)
        REFERENCES configurations (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_configuration_apns_cfg ON configuration_apns (configuration_id);

COMMENT ON TABLE configuration_apns IS
    'Список APN конфигурации (дочерняя таблица, полная замена). Применяется на устройстве как override APN (Device Owner, API 28+)';
COMMENT ON COLUMN configuration_apns.password IS
    'Пароль APN — УЧЁТНЫЕ ДАННЫЕ: в логи (сервер/устройство) не попадает никогда (04-security-mdm.md §1.2)';
COMMENT ON COLUMN configuration_apns.apn_types IS
    'Битовая маска TelephonyManager.TYPE_* (default=1, mms=2, supl=4, dun=8, hipri=16, ...)';
COMMENT ON COLUMN configuration_apns.network_type_bitmask IS
    'Битовая маска TelephonyManager.NETWORK_TYPE_* (NULL — без ограничения по типу сети)';

ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS apn_override_enabled BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN configurations.apn_override_enabled IS
    'Применять APN из configuration_apns как override APN на устройстве. ОПАСНО: неверная точка доступа может оборвать мобильную связь (04-security-mdm.md §3)';
