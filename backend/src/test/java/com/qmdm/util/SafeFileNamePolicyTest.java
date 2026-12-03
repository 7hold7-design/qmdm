package com.qmdm.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты политики безопасных имён файлов ({@link SafeFileNamePolicy}).
 *
 * <p>Проверяется ровно то, что отделяет «загрузку файла» от «произвольной записи на диск»:
 * разделители пути и {@code ..} в имени не должны попадать ни в расширение, ни в итоговый
 * путь. Дефект {@code tainted-file-path} (CWE-23) на боевом контуре невидим: загрузка
 * «обычного» файла работает одинаково и с уязвимостью, и без неё, поэтому инварианты
 * зафиксированы тестами.
 */
class SafeFileNamePolicyTest {

    @Test
    @DisplayName("Расширение берётся только как «точка + буквы/цифры»")
    void extractsSafeExtension() {
        assertEquals(".apk", SafeFileNamePolicy.safeExtension("qmdm-launcher.apk"));
        assertEquals(".PNG", SafeFileNamePolicy.safeExtension("icon.PNG").toUpperCase());
        assertEquals(".png", SafeFileNamePolicy.safeExtension("icon.PNG"), "приводится к нижнему регистру");
    }

    @Test
    @DisplayName("Разделители пути и «..» в имени не попадают в расширение (главный инвариант)")
    void rejectsPathTraversalInName() {
        // Либо расширения нет вовсе, либо в него попадает только «.буквы/цифры» после
        // ПОСЛЕДНЕЙ точки — сегменты пути отбрасываются целиком. Ни разделителей, ни «..».
        assertEquals("", SafeFileNamePolicy.safeExtension("a.b/../../../../srv/x"));
        assertEquals("", SafeFileNamePolicy.safeExtension("file.txt%00/.."));
        assertEquals("", SafeFileNamePolicy.safeExtension("evil. jsp"));

        String withBackslashes = SafeFileNamePolicy.safeExtension("payload.\\..\\..\\webapps\\evil.war");
        assertEquals(".war", withBackslashes, "сегменты пути отброшены, остаётся безобидное расширение");
        assertFalse(withBackslashes.contains("\\"));
        assertFalse(withBackslashes.contains(".."));
    }

    @Test
    @DisplayName("Имя без точки, пустое и null дают файл без расширения")
    void handlesMissingExtension() {
        assertEquals("", SafeFileNamePolicy.safeExtension(null));
        assertEquals("", SafeFileNamePolicy.safeExtension(""));
        assertEquals("", SafeFileNamePolicy.safeExtension("noextension"));
        assertEquals("", SafeFileNamePolicy.safeExtension("trailingdot."), "точка в конце — не расширение");
    }

    @Test
    @DisplayName("Слишком длинное расширение отбрасывается")
    void rejectsTooLongExtension() {
        assertEquals("", SafeFileNamePolicy.safeExtension("file.abcdefghijk"));
    }

    @Test
    @DisplayName("Итоговое имя — UUID + безопасное расширение, ввода клиента в нём нет")
    void generatedNameIsUuidBased() {
        String name = SafeFileNamePolicy.safeFileName("a.b/../../../etc/passwd");
        assertTrue(name.matches("[0-9a-fA-F-]{36}"), "UUID + (пустое) расширение: " + name);
        assertFalse(name.contains(".."));
        assertFalse(name.contains("/"));

        String apk = SafeFileNamePolicy.safeFileName("launcher.apk");
        assertTrue(apk.endsWith(".apk"));
        assertTrue(apk.matches("[0-9a-fA-F-]{36}\\.apk"));
    }

    @Test
    @DisplayName("resolveWithin держит путь внутри каталога и нормализует его")
    void resolvesInsideDirectory() {
        Path base = Paths.get("uploads", "apk");
        Path resolved = SafeFileNamePolicy.resolveWithin(base, "abc.apk");

        assertEquals(base.toAbsolutePath().normalize().resolve("abc.apk"), resolved);
        assertTrue(resolved.startsWith(base.toAbsolutePath().normalize()));
    }

    @Test
    @DisplayName("resolveWithin отказывает при выходе за каталог (двойная защита)")
    void refusesTraversalEvenForUnsafeName() {
        Path base = Paths.get("uploads", "apk");
        assertThrows(IllegalArgumentException.class,
                () -> SafeFileNamePolicy.resolveWithin(base, "../outside.txt"));
        assertThrows(IllegalArgumentException.class,
                () -> SafeFileNamePolicy.resolveWithin(base, "a/../../etc/passwd"));
    }

    @Test
    @DisplayName("resolveWithin отказывает на пустом имени и на самом каталоге")
    void refusesBlankAndDirectoryItself() {
        Path base = Paths.get("uploads", "apk");
        assertThrows(IllegalArgumentException.class, () -> SafeFileNamePolicy.resolveWithin(base, ""));
        assertThrows(IllegalArgumentException.class, () -> SafeFileNamePolicy.resolveWithin(base, "."));
    }
}
