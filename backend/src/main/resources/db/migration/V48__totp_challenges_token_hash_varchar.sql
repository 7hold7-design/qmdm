-- V48: исправление типа колонки totp_challenges.token_hash (инцидент выкатки 2026-12-11).
--
-- Причина: в V47 колонка была объявлена как CHAR(64), а сущность TotpChallenge маппит
-- String -> varchar. Hibernate (ddl-auto: validate) на боевом контуре не поднял приложение:
--   Schema-validation: wrong column type encountered in column [token_hash] in table [totp_challenges];
--   found [bpchar (Types#CHAR)], but expecting [varchar(255) (Types#VARCHAR)]
-- Применённую миграцию править нельзя (flyway_schema_history) — поэтому исправление отдельным файлом.
--
-- Идемпотентно: повторный запуск безвреден (тип уже VARCHAR(64)).

ALTER TABLE totp_challenges
    ALTER COLUMN token_hash TYPE VARCHAR(64);

COMMENT ON COLUMN totp_challenges.token_hash IS
    'SHA-256 hex опакового токена (32 байта SecureRandom -> 43 симв. Base64url -> 64 hex). Тип VARCHAR(64) — согласован с сущностью (V48).';
