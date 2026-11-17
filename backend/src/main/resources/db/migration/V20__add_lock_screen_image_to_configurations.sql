-- V20__add_lock_screen_image_to_configurations.sql
-- Раздельные обои: фон рабочего стола (лаунчер + системные обои) и заставка (экран блокировки).
-- Изображения хранятся как URL; режим изменения управляет тем, что применять на устройстве.

ALTER TABLE configurations ADD COLUMN IF NOT EXISTS lock_screen_image_url TEXT;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS wallpaper_change_mode VARCHAR(16);
