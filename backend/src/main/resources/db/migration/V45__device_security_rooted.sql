-- V45: детект root на устройстве (отчёт безопасности G9) → compliance DEVICE_ROOTED.
--
-- Колонка NULLABLE осознанно: NULL означает «отчёт с этим полем не приходил»
-- (устройства со старым APK), а не «не рутован». Нарушение фиксируется только по TRUE.
-- Значение приходит из недоверенного контура /rest/** и нормализуется сервисом
-- (DeviceSecurityService: Boolean.TRUE.equals(...)).
ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_rooted BOOLEAN;
