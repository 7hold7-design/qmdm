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
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Transient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Страж соответствия сущности APN и миграции V39.
 *
 * <p><b>Зачем этот тест.</b> На проде Hibernate работает с {@code ddl-auto: validate}, а имя
 * колонки выводится из имени поля. Для {@code mtuV4}/{@code mtuV6} вывод дал
 * {@code mtuv4}/{@code mtuv6} (подчёркивание перед цифрой не вставляется), тогда как в миграции
 * колонки называются {@code mtu_v4}/{@code mtu_v6}. Приложение <b>не поднялось на боевом
 * контуре</b>: {@code Schema-validation: missing column [mtuv4] in table [configuration_apns]} —
 * и это не видно ни компилятору, ни тестам на моках (локальной БД у проекта нет).
 *
 * <p>Проверка не требует БД:
 * <ol>
 *   <li>все поля {@link ConfigurationApn} обязаны иметь <b>явный</b> {@code @Column}/
 *       {@code @JoinColumn} — никакого неявного вывода имён (источник дефекта);</li>
 *   <li>набор колонок сущности обязан <b>совпадать</b> с набором колонок из
 *       {@code V39__configuration_apn_settings.sql}.</li>
 * </ol>
 */
class ConfigurationApnSchemaTest {

    private static final Pattern TABLE = Pattern.compile(
            "CREATE TABLE IF NOT EXISTS\\s+configuration_apns\\s*\\((.*?)\\)\\s*;",
            Pattern.DOTALL);

    /** Колонки из SQL-миграции (без служебных элементов CONSTRAINT). */
    private static Set<String> sqlColumns() throws Exception {
        String sql;
        try (InputStream in = ConfigurationApnSchemaTest.class
                .getResourceAsStream("/db/migration/V39__configuration_apn_settings.sql")) {
            assertNotNull(in, "миграция V39 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher matcher = TABLE.matcher(sql);
        if (!matcher.find()) {
            fail("не найден CREATE TABLE configuration_apns в миграции V39");
        }
        Set<String> columns = new LinkedHashSet<>();
        for (String rawLine : matcher.group(1).split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("--")) {
                continue;
            }
            String name = line.split("\\s+")[0];
            // Колонка — только «обычный» нижнерегистровый идентификатор. Так отсекаются
            // служебные строки (CONSTRAINT, REFERENCES — продолжение внешнего ключа в V39).
            if (!name.matches("[a-z][a-z0-9_]*")) {
                continue;
            }
            columns.add(name);
        }
        return columns;
    }

    /**
     * Колонки сущности.
     *
     * @param strict {@code true} — поле без явной аннотации считается ошибкой (для новых
     *               сущностей APN); {@code false} — собираются только явные колонки
     *               (для давних сущностей проекта, где часть имён выводится неявно)
     */
    private static Set<String> entityColumns(Class<?> entity, boolean strict) {
        Set<String> columns = new LinkedHashSet<>();
        for (Field field : entity.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isAnnotationPresent(Transient.class)) {
                continue;
            }
            Column column = field.getAnnotation(Column.class);
            JoinColumn join = field.getAnnotation(JoinColumn.class);
            if (column != null) {
                columns.add(column.name().isEmpty() ? field.getName() : column.name());
            } else if (join != null) {
                columns.add(join.name());
            } else if (strict) {
                fail("поле " + entity.getSimpleName() + "." + field.getName()
                        + " без явного @Column/@JoinColumn: неявный вывод имён — источник дефекта"
                        + " «missing column» на проде (ddl-auto: validate)");
            }
        }
        return columns;
    }

    @Test
    @DisplayName("configuration_apns: набор колонок сущности совпадает с миграцией V39")
    void entityColumnsMatchMigration() throws Exception {
        assertEquals(sqlColumns(), entityColumns(ConfigurationApn.class, true));
    }

    @Test
    @DisplayName("MTU-колонки названы mtu_v4/mtu_v6 (а не mtuv4/mtuv6)")
    void mtuColumnsUseUnderscore() throws Exception {
        Set<String> columns = sqlColumns();
        assertTrue(columns.contains("mtu_v4") && columns.contains("mtu_v6"),
                "в миграции ожидались колонки mtu_v4 и mtu_v6 (дефект выкатки 2026-11-30)");
    }

    @Test
    @DisplayName("configurations.apn_override_enabled задан явной колонкой")
    void configurationFlagHasExplicitColumn() {
        assertTrue(entityColumns(Configuration.class, false).contains("apn_override_enabled"),
                "у Configuration.apnOverrideEnabled должен быть явный @Column(name = \"apn_override_enabled\")");
    }
}
