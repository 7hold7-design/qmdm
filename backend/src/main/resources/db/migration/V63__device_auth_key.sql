-- V63: per-device ключ HMAC-подписи контура устройств (2026-12-26, ADR-030).
--
-- Зачем: контур /rest/** защищён HMAC-подписью, но её ключ был ОБЩИМ на весь парк и лежал
-- в APK compile-time константой (обфускация R8 её не скрывает). Владелец APK мог подписывать
-- запросы от имени любого устройства, включая необратимые (factory_reset/reboot).
--
-- Решение: уникальный ключ на устройство. Сервер генерирует его при enrollment, клиент хранит
-- в Android Keystore и подписывает только им; сервер выбирает ключ по {number} из пути.
--
-- Хранение:
--   auth_key_enc  — ключ ЗАШИФРОВАННЫМ (AES-256-GCM; ключ шифрования — QMDM_AUTH_KEY_ENC_KEY).
--                   Открытым текстом не хранится (04-security-mdm.md §1.3).
--   auth_key_hash — SHA-256 (hex) от ключа: быстрые операции/страховка; сам ключ подписи не он.
--   auth_key_issued_at / auth_key_version — учёт выдачи и ротации.
--
-- Миграция аддитивна: старые строки получают NULL-ключ; устройство получит его при следующем
-- enrollment (у нас парка нет — оба тестовых устройства перепрошиваются, ADR-030 §2 п.6).

ALTER TABLE devices ADD COLUMN IF NOT EXISTS auth_key_enc text;
ALTER TABLE devices ADD COLUMN IF NOT EXISTS auth_key_hash varchar(64);
ALTER TABLE devices ADD COLUMN IF NOT EXISTS auth_key_issued_at timestamptz;
ALTER TABLE devices ADD COLUMN IF NOT EXISTS auth_key_version integer NOT NULL DEFAULT 0;
