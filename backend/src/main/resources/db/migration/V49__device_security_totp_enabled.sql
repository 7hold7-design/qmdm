-- V49: статус второго фактора (TOTP) на устройстве → карточка устройства в панели
-- (`plan-totp-stepup.md` §7.3 п.2, спецификация `plan-device-totp-status.md`).
--
-- Колонка NULLABLE осознанно: NULL = «устройство не сообщало это поле» (старый APK,
-- ещё не присылавший его) — в панели это отображается как «нет данных», а не как «выключено».
-- Значение приходит из недоверенного контура /rest/** и переносится как Boolean-факт
-- (DeviceSecurityService.saveReport) — ни секрета TOTP, ни кодов на сервер не попадает.
ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_totp_enabled BOOLEAN;

COMMENT ON COLUMN devices.security_totp_enabled IS
    'Второй фактор (TOTP) включён на устройстве (отчёт G9/R21). NULL — устройство поле не сообщало (старый APK); секрет и коды на сервер не передаются.';
