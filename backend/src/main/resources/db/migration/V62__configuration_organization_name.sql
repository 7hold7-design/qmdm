-- V62: название организации (2026-12-23).
--
-- Зачем: Samsung One UI на organization-owned устройстве (Device Owner) показывает
-- «Это устройство принадлежит организации». Текст рисует ПЛАТФОРМА, и задать имя можно
-- только через DO-API DevicePolicyManager.setOrganizationName(admin, name). Раньше клиент
-- его не вызывал, поэтому вместо имени показывалась общая формулировка.
--
-- Колонка NULLABLE: NULL/пусто = «не задавать» — поведение уже развёрнутых конфигураций и
-- старых APK не меняется (они поле просто не читают). Политика обратима: очистка поля даёт
-- setOrganizationName(admin, null). Тип задан явно (VARCHAR(255)) под ddl-auto: validate.

ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS organization_name VARCHAR(255);

COMMENT ON COLUMN configurations.organization_name IS
    'Название организации (Device Owner, setOrganizationName). NULL = не задавать';
