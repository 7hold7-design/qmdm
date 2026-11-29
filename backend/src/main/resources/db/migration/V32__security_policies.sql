-- Политики безопасности конфигурации (Спринт C, G9): CA-сертификаты, шифрование, VPN.
--
-- Контекст: MDM управлял киоском и политиками устройства, но не отвечал на требования
-- корпоративной безопасности из матрицы сравнения (memory-bank/competitive-analysis.md §2):
--   * CA-сертификаты раздавались только из assets APK (CertInstaller, R.array.certificates,
--     список по умолчанию ПУСТ) — из панели их добавить было нельзя;
--   * шифрование хранилища / парольная политика не контролировались и не проверялись;
--   * VPN (always-on / lockdown) отсутствовал полностью.
--
-- ГРАНИЦЫ (осознанные, .clinerules/04-security-mdm.md §1, §4):
--   * Хранятся ТОЛЬКО публичные CA-сертификаты (PEM). Приватные ключи и пароли VPN через
--     панель НЕ передаются никогда — секреты живут на устройстве (Android Keystore).
--     Сам профиль VPN настраивает VPN-приложение; панель задаёт лишь пакет и флаги.
--   * `require_encryption` — НЕ «включаем шифрование», а «требуем и проверяем»: на
--     устройствах с FBE (Android 7+) хранилище уже зашифровано, а `setStorageEncryption`
--     практически no-op. Реальная ценность — статус в отчёте устройства + compliance-код.
--
-- Схема:
--   * `managed_certificates`        — реестр публичных CA (PEM), загруженных из панели;
--   * `configuration_certificates`  — привязка CA к конфигурации (M2M, как приложения);
--   * `configurations.security_*`   — политики шифрования/пароля/VPN (требования);
--   * `devices.security_*`          — результат отчёта устройства (денормализация для compliance).

-- ================= Публичные CA-сертификаты =================

CREATE TABLE IF NOT EXISTS managed_certificates (
    id          BIGSERIAL     PRIMARY KEY,
    name        VARCHAR(255)  NOT NULL,          -- имя для UI (вводит админ; недоверенное — валидируется)
    subject     VARCHAR(512),                    -- subject DN из X.509 (пересчитывается на сервере)
    issuer      VARCHAR(512),                    -- issuer DN из X.509
    serial      VARCHAR(128),                    -- серийный номер сертификата (hex)
    not_before  TIMESTAMP,                       -- срок действия: начало
    not_after   TIMESTAMP,                       -- срок действия: конец (UI предупреждает об истечении)
    sha256      VARCHAR(64)   NOT NULL,          -- SHA-256 содержимого PEM (hex) — контроль целостности
    pem         TEXT          NOT NULL,          -- сам сертификат (ПУБЛИЧНЫЙ, не секрет)
    created_by  VARCHAR(128),                    -- логин администратора, загрузившего CA
    created_at  TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT ux_managed_certificates_sha256 UNIQUE (sha256)
);

CREATE INDEX IF NOT EXISTS idx_managed_certificates_name ON managed_certificates (name);

COMMENT ON TABLE  managed_certificates IS 'Реестр публичных CA-сертификатов (PEM), раздаваемых устройствам; приватных ключей не содержит';
COMMENT ON COLUMN managed_certificates.pem IS 'Публичный CA в формате PEM — НЕ секрет (в отличие от приватного ключа, который через панель не передаётся)';
COMMENT ON COLUMN managed_certificates.sha256 IS 'SHA-256 содержимого PEM: устройство сверяет перед установкой, сервер — при дедупликации';
COMMENT ON COLUMN managed_certificates.created_by IS 'Логин администратора (пароль/токен не пишутся)';

-- ================= Привязка CA к конфигурации =================

CREATE TABLE IF NOT EXISTS configuration_certificates (
    id               BIGSERIAL    PRIMARY KEY,
    configuration_id VARCHAR(255) NOT NULL,
    certificate_id   BIGINT       NOT NULL,
    CONSTRAINT ux_configuration_certificates UNIQUE (configuration_id, certificate_id),
    CONSTRAINT fk_config_cert_config FOREIGN KEY (configuration_id)
        REFERENCES configurations (id) ON DELETE CASCADE,
    CONSTRAINT fk_config_cert_cert FOREIGN KEY (certificate_id)
        REFERENCES managed_certificates (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_configuration_certificates_cfg  ON configuration_certificates (configuration_id);
CREATE INDEX IF NOT EXISTS idx_configuration_certificates_cert ON configuration_certificates (certificate_id);

COMMENT ON TABLE configuration_certificates IS 'Какие CA-сертификаты получает устройство данной конфигурации (M2M)';

-- ================= Политики безопасности конфигурации =================

ALTER TABLE configurations
    -- Encryption / парольная политика (расширение существующего password_mode).
    ADD COLUMN IF NOT EXISTS require_encryption        BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS password_min_length       INTEGER,
    ADD COLUMN IF NOT EXISTS password_expiration_days  INTEGER,
    ADD COLUMN IF NOT EXISTS keyguard_timeout_secs     INTEGER,
    -- VPN (always-on / lockdown). Пакет VPN настраивается приложением; панель задаёт только флаги.
    ADD COLUMN IF NOT EXISTS vpn_enabled               BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS vpn_package               VARCHAR(255),
    ADD COLUMN IF NOT EXISTS vpn_always_on             BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS vpn_lockdown              BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN configurations.require_encryption IS
    'Требовать шифрование хранилища: на FBE-устройствах проверяется (а не включается), статус приходит в отчёте';
COMMENT ON COLUMN configurations.password_min_length IS
    'Минимальная длина пароля/PIN (NULL — не задано); применяется вместе с password_mode';
COMMENT ON COLUMN configurations.password_expiration_days IS
    'Срок действия пароля в днях (NULL — не задано)';
COMMENT ON COLUMN configurations.keyguard_timeout_secs IS
    'Тайм-аут блокировки экрана в секундах (NULL — не задано)';
COMMENT ON COLUMN configurations.vpn_package IS
    'PackageId VPN-приложения для always-on/lockdown (сам профиль VPN панель не хранит)';
COMMENT ON COLUMN configurations.vpn_lockdown IS
    'VPN lockdown: трафик без VPN блокируется. ОПАСНО — риск потери связи с устройством (04-security-mdm.md §3)';

-- ================= Результат отчёта устройства =================

ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS security_encryption_status VARCHAR(32),
    ADD COLUMN IF NOT EXISTS security_vpn_active        BOOLEAN,
    ADD COLUMN IF NOT EXISTS security_vpn_package       VARCHAR(255),
    ADD COLUMN IF NOT EXISTS security_ca_count          INTEGER,
    ADD COLUMN IF NOT EXISTS security_reported_at       TIMESTAMP;

COMMENT ON COLUMN devices.security_encryption_status IS
    'Статус шифрования хранилища из отчёта устройства (ENCRYPTED/UNENCRYPTED/UNKNOWN/...); секретов не содержит';
COMMENT ON COLUMN devices.security_vpn_active IS
    'Активен ли always-on VPN на устройстве (из отчёта)';
COMMENT ON COLUMN devices.security_ca_count IS
    'Сколько CA-сертификатов установлено на устройстве (из отчёта; сверяется с привязанными к конфигурации)';
COMMENT ON COLUMN devices.security_reported_at IS
    'Когда получен последний отчёт о состоянии безопасности';

