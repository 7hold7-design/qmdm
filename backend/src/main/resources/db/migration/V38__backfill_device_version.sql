-- V38: бэкфилл отсутствующих версий оптимистичной блокировки.
--
-- Дефект (найден на стенде 2026-11-29 при привязке устройства к группе):
--   java.lang.NullPointerException: Cannot invoke "java.lang.Long.longValue()" because "current" is null
--       at org.hibernate.engine.internal.Versioning.increment
-- Hibernate не может инкрементировать версию, если в строке она NULL: строка обновляется
-- «грязной» проверкой при commit → падает с «Could not commit JPA transaction».
--
-- Почему NULL вообще появился: колонка `devices.version` (V1) объявлена без NOT NULL и без DEFAULT,
-- поэтому строки, вставленные напрямую (импорт устройств, ручные insert-ы), остались с NULL —
-- версию проставляет Hibernate только при собственной вставке.
--
-- Исправление — привести существующие строки к корректному стартовому значению:
-- дальше версию ведёт Hibernate (при каждой записи инкремент).
UPDATE devices SET version = 0 WHERE version IS NULL;

-- Страховка на будущее: новые строки всегда приходят с версией от Hibernate, а прямые вставки
-- (импорт, SQL) больше не оставят NULL.
ALTER TABLE devices ALTER COLUMN version SET DEFAULT 0;

COMMENT ON COLUMN devices.version IS
    'Оптимистичная блокировка Hibernate (@Version). NULL недопустим: обновление такой строки падает при commit';
