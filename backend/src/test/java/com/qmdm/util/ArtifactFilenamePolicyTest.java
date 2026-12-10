package com.qmdm.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты читаемого имени артефакта ({@link ArtifactFilenamePolicy}).
 *
 * <p>Проверяется ровно то, из-за чего файл и сохранялся с непонятным именем: имя обязано
 * содержать <b>вид артефакта, имя устройства и время</b>, а значение из заголовка обязано
 * быть безопасным (без кавычек, переводов строк и путей), потому что имя устройства —
 * пользовательский (недоверенный) ввод.
 */
class ArtifactFilenamePolicyTest {

    private static final LocalDateTime WHEN = LocalDateTime.of(2026, 12, 4, 15, 30, 0);

    @Test
    @DisplayName("Снимок экрана: screenshot-<устройство>-<yyyyMMdd-HHmmss>.png")
    void buildsScreenshotName() {
        String name = ArtifactFilenamePolicy.build(
                "SCREENSHOT", "screenshot.png", "image/png", "Test Device", WHEN);
        assertEquals("screenshot-Test Device-20261204-153000.png", name);
    }

    @Test
    @DisplayName("Выгруженный файл сохраняет своё имя и расширение, добавляя устройство и время")
    void buildsPulledFileName() {
        String name = ArtifactFilenamePolicy.build(
                "PULLED_FILE", "/sdcard/Download/report.pdf", "application/pdf", "Kiosk-1", WHEN);
        assertEquals("report-Kiosk-1-20261204-153000.pdf", name);
    }

    @Test
    @DisplayName("Расширение берётся из MIME, если в имени его нет")
    void fallsBackToMimeExtension() {
        String name = ArtifactFilenamePolicy.build(
                "PULLED_FILE", "noext", "image/jpeg", "D", WHEN);
        assertEquals("noext-D-20261204-153000.jpg", name);
    }

    @Test
    @DisplayName("Имя устройства фильтруется: кавычки, переводы строк и пути не попадают в заголовок")
    void sanitizesDeviceName() {
        String name = ArtifactFilenamePolicy.build(
                "SCREENSHOT", "screenshot.png", "image/png",
                "Evil\"\r\nX: y/../../etc", WHEN);

        assertFalse(name.contains("\""), name);
        assertFalse(name.contains("\n"), name);
        assertFalse(name.contains("\r"), name);
        assertFalse(name.contains("/"), name);
        assertFalse(name.contains("\\"), name);
        assertTrue(name.startsWith("screenshot-"), name);
        assertTrue(name.endsWith(".png"), name);
    }

    @Test
    @DisplayName("Кириллица в имени устройства сохраняется (читаемое имя для русских названий)")
    void keepsCyrillicDeviceName() {
        String name = ArtifactFilenamePolicy.build(
                "SCREENSHOT", "screenshot.png", "image/png", "Касса №1", WHEN);
        assertTrue(name.contains("Касса"), name);
        assertTrue(name.endsWith(".png"), name);
    }

    @Test
    @DisplayName("Без времени имя не содержит отметку, но остаётся читаемым")
    void withoutTimestamp() {
        String name = ArtifactFilenamePolicy.build("SCREENSHOT", null, null, "Dev", null);
        assertEquals("screenshot-Dev.png", name);
    }

    @Test
    @DisplayName("Пустые входные данные дают безопасное имя")
    void handlesMissingInputs() {
        assertEquals("screenshot.png",
                ArtifactFilenamePolicy.build("SCREENSHOT", null, "image/png", null, null));
        assertEquals("file.bin",
                ArtifactFilenamePolicy.build("PULLED_FILE", null, null, null, null));
    }

    @Test
    @DisplayName("Слишком длинное имя обрезается, расширение сохраняется")
    void truncatesLongName() {
        String name = ArtifactFilenamePolicy.build(
                "SCREENSHOT", "screenshot.png", "image/png", "A".repeat(300), WHEN);
        assertTrue(name.length() <= 120, "длина: " + name.length());
        assertTrue(name.endsWith(".png"), name);
    }
}
