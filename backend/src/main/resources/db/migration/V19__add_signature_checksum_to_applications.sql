-- V19__add_signature_checksum_to_applications.sql
-- Signature checksum подписи APK (Base64url-no-padding SHA-256 сертификата).
-- Используется в QR-коде развертывания (Android PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM).

ALTER TABLE applications ADD COLUMN IF NOT EXISTS signature_checksum VARCHAR(64);
