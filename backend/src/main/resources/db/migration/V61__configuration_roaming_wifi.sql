-- V61: передача данных в роуминге и правило «гасить Wi-Fi при APN+роуминге» (2026-12-21).
--
-- Зачем: у части SIM мобильные данные доступны только в роуминге (закрытый контур оператора), а при
-- активном APN Wi-Fi «перехватывает» трафик. Оба поведения — осознанные решения администратора,
-- поэтому хранятся явными флагами конфигурации, а не скрытой логикой.
--
-- Значения nullable: NULL и FALSE трактуются одинаково («выключено»), что сохраняет поведение
-- уже развёрнутых устройств без изменений.
--
-- Флаг turn_off_wifi_with_apn сам по себе ничего не делает на устройстве: сервер выводит из него
-- производное значение ServerConfig.wifi = false (только при включённых apn_override_enabled
-- и allow_data_roaming) — Wi-Fi переключает существующий контур config.wifi.

ALTER TABLE configurations ADD COLUMN IF NOT EXISTS allow_data_roaming BOOLEAN;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS turn_off_wifi_with_apn BOOLEAN;
