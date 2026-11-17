-- 1. Нормализуем существующие данные, чтобы CHECK не падал:
--    пустые строки и невалидные package_id превращаем в NULL (= «все приложения»)
UPDATE logging_rules
SET package_id = NULL
WHERE package_id IS NOT NULL
  AND (trim(package_id) = ''
       OR package_id !~ '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$');

-- 2. Добавляем ограничение
ALTER TABLE logging_rules
    ADD CONSTRAINT chk_logging_rules_package_id
    CHECK (package_id IS NULL
           OR package_id ~ '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$');
