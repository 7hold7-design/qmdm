-- V18__add_wifi_provisioning_to_configurations.sql
-- Поля Wi-Fi для формирования QR-кода развертывания (Android Enterprise provisioning)

ALTER TABLE configurations ADD COLUMN IF NOT EXISTS wifi_ssid     VARCHAR(64);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS wifi_password VARCHAR(128);
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS wifi_security VARCHAR(16);
