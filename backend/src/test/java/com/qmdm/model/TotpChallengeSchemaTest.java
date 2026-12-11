package com.qmdm.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.persistence.Column;
import jakarta.persistence.Transient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Страж соответствия сущностей TOTP и миграции {@code V47__users_totp.sql}.
 *
 * <p><b>Зачем.</b> Новая таблица и пять новых колонок {@code users} идут в прод на боевой
 * контур, где Hibernate работает с {@code ddl-auto: validate}. Имя колонки выводится из имени
 * поля, и «угадывание» уже ломало выкатку ({@code mtuv4}/{@code mtuv6}, миграция V39) —
 * приложение не поднималось: {@code Schema-validation: missing column}. Поэтому:
 * <ol>
 *   <li>все поля {@link TotpChallenge} имеют <b>явный</b> {@code @Column};</li>
 *   <li>набор колонок сущности совпадает с {@code CREATE TABLE totp_challenges} из V47;</li>
 *   <li>пять колонок {@code users.totp_*} присутствуют в миграции и заданы явно в {@link User}.</li>
 * </ol>
 */
class TotpChallengeSchemaTest {

    private static final Pattern TABLE = Pattern.compile(
            "CREATE TABLE IF NOT EXISTS\\s+totp_challenges\\s*\\((.*?)\\)\\s*;", Pattern.DOTALL);

    private static String migration() throws Exception {
        try (InputStream in = TotpChallengeSchemaTest.class
                .getResourceAsStream("/db/migration/V47__users_totp.sql")) {
            assertNotNull(in, "миграция V47 должна быть в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Колонки из {@code CREATE TABLE totp_challenges}. */
    private static Set<String> sqlChallengeColumns(String sql) {
        Matcher matcher = TABLE.matcher(sql);
        if (!matcher.find()) {
            fail("не найден CREATE TABLE totp_challenges в миграции V47");
        }
        Set<String> columns = new LinkedHashSet<>();
        for (String rawLine : matcher.group(1).split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("--")) {
                continue;
            }
            String name = line.split("\\s+")[0];
            if (name.matches("[a-z][a-z0-9_]*")) {
                columns.add(name);
            }
        }
        return columns;
    }

    /** Колонки сущности: {@code strict} — требовать явный {@code @Column} у каждого поля. */
    private static Set<String> entityColumns(Class<?> entity, boolean strict) {
        Set<String> columns = new LinkedHashSet<>();
        for (Field field : entity.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isAnnotationPresent(Transient.class)) {
                continue;
            }
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                columns.add(column.name().isEmpty() ? field.getName() : column.name());
            } else if (strict) {
                fail("поле " + entity.getSimpleName() + "." + field.getName()
                        + " без явного @Column: неявный вывод имён — источник дефекта"
                        + " «missing column» на проде (ddl-auto: validate)");
            }
        }
        return columns;
    }

    @Test
    @DisplayName("totp_challenges: колонки сущности совпадают с миграцией V47 (все — явные)")
    void challengeColumnsMatchMigration() throws Exception {
        assertEquals(sqlChallengeColumns(migration()), entityColumns(TotpChallenge.class, true));
    }

    @Test
    @DisplayName("users.totp_*: пять колонок объявлены в V47 и заданы явными @Column в User")
    void userTotpColumnsExplicit() throws Exception {
        String sql = migration();
        Set<String> entity = entityColumns(User.class, false);
        for (String column : Set.of("totp_secret_enc", "totp_enabled", "totp_confirmed_at",
                "totp_recovery_hashes", "totp_last_step")) {
            assertTrue(sql.contains("ADD COLUMN IF NOT EXISTS " + column),
                    "в миграции V47 ожидалась колонка " + column);
            assertTrue(entity.contains(column),
                    "у User." + column + " должен быть явный @Column(name = \"" + column + "\")");
        }
        assertTrue(sql.contains("DEFAULT FALSE"),
                "totp_enabled обязан иметь DEFAULT FALSE (существующие пользователи — без 2FA)");
    }

    @Test
    @DisplayName("Назначения challenge ограничены CHECK (LOGIN | SETUP)")
    void purposeCheckConstraint() throws Exception {
        String sql = migration();
        assertTrue(sql.contains("ck_totp_challenges_purpose"), "нужен CHECK на purpose");
        assertTrue(sql.contains("'LOGIN'") && sql.contains("'SETUP'"));
        assertEquals(TotpChallenge.PURPOSE_LOGIN, "LOGIN");
        assertEquals(TotpChallenge.PURPOSE_SETUP, "SETUP");
    }

    @Test
    @DisplayName("token_hash: тип VARCHAR(64) (V48), а не CHAR — иначе schema-validation не пустит backend")
    void tokenHashIsVarchar() throws Exception {
        // Инцидент выкатки 2026-12-11: в V47 колонка была CHAR(64), а сущность маппит String -> varchar.
        // Hibernate не поднял приложение:
        //   Schema-validation: wrong column type encountered in column [token_hash]
        //   found [bpchar (Types#CHAR)], but expected [varchar (Types#VARCHAR)]
        try (InputStream in = TotpChallengeSchemaTest.class
                .getResourceAsStream("/db/migration/V48__totp_challenges_token_hash_varchar.sql")) {
            assertNotNull(in, "нужна миграция V48, приводящая token_hash к VARCHAR(64)");
            String fix = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(fix.contains("ALTER COLUMN token_hash TYPE VARCHAR(64)"),
                    "V48 обязана менять тип token_hash на VARCHAR(64)");
        }

        // Сущность обязана объявлять ту же длину — тогда validate ожидает varchar(64).
        Field field = TotpChallenge.class.getDeclaredField("tokenHash");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column);
        assertEquals(64, column.length(), "у TotpChallenge.tokenHash должна быть length = 64");
    }
}
