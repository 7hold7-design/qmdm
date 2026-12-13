package com.qmdm.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Тесты {@link AppIconPolicy} — нормализация «своего» ярлыка приложения.
 *
 * <p>Значения приходят из панели (недоверенный ввод), а URL картинки устройство скачивает
 * (Glide) — поэтому проверки схемы и мусора обязаны быть покрыты тестами
 * ({@code .clinerules/04-security-mdm.md} §2).
 */
class AppIconPolicyTest {

    // --- название ярлыка ---

    @Test
    @DisplayName("Название: обрезка пробелов и пустое значение → null (системное название)")
    void labelIsTrimmedAndEmptyBecomesNull() {
        assertEquals("Касса №1", AppIconPolicy.normalizeLabel("  Касса №1 "));
        assertNull(AppIconPolicy.normalizeLabel(null));
        assertNull(AppIconPolicy.normalizeLabel(""));
        assertNull(AppIconPolicy.normalizeLabel("   "));
        assertNull(AppIconPolicy.normalizeLabel("\n\t"));
    }

    @Test
    @DisplayName("Название: управляющие символы удаляются (многострочность не ломает ярлык)")
    void labelDropsControlCharacters() {
        assertEquals("СкладРТ", AppIconPolicy.normalizeLabel("Склад\r\nРТ"));
        assertEquals("A B", AppIconPolicy.normalizeLabel("A\u0007 B"));
    }

    @Test
    @DisplayName("Название: обрезается до 255 символов")
    void labelIsTruncated() {
        String longLabel = "ж".repeat(300);
        String normalized = AppIconPolicy.normalizeLabel(longLabel);
        assertEquals(AppIconPolicy.MAX_LABEL_LENGTH, normalized.length());
    }

    // --- картинка ярлыка ---

    @Test
    @DisplayName("URL: разрешены только http/https")
    void urlAllowsOnlyHttpSchemes() {
        assertEquals("https://qmdm.qrity.kz/files/icons/a.png",
                AppIconPolicy.normalizeUrl(" https://qmdm.qrity.kz/files/icons/a.png "));
        assertEquals("http://192.168.1.10/icon.png",
                AppIconPolicy.normalizeUrl("http://192.168.1.10/icon.png"));
        assertEquals("HTTPS://qmdm.qrity.kz/i.png",
                AppIconPolicy.normalizeUrl("HTTPS://qmdm.qrity.kz/i.png"));
    }

    @Test
    @DisplayName("URL: опасные и относительные схемы отвергаются (javascript:, data:, file:, /path)")
    void urlRejectsDangerousSchemes() {
        assertNull(AppIconPolicy.normalizeUrl("javascript:alert(1)"));
        assertNull(AppIconPolicy.normalizeUrl("data:image/png;base64,AAAA"));
        assertNull(AppIconPolicy.normalizeUrl("content://media/external/images/1"));
        assertNull(AppIconPolicy.normalizeUrl("file:///etc/passwd"));
        assertNull(AppIconPolicy.normalizeUrl("/files/icons/a.png"));
        assertNull(AppIconPolicy.normalizeUrl("ftp://host/a.png"));
        assertNull(AppIconPolicy.normalizeUrl("https://"));
        assertNull(AppIconPolicy.normalizeUrl("https:/qmdm.qrity.kz/a.png"));
    }

    @Test
    @DisplayName("URL: пробелы отклоняются, управляющие символы вычищаются, слишком длинные — нет")
    void urlRejectsWhitespaceAndOverlong() {
        // Пробел в адресе — признак мусора (перенос строки, наоборот, вычищается как мусор форматирования).
        assertNull(AppIconPolicy.normalizeUrl("https://qmdm.qrity.kz/my icon.png"));
        assertNull(AppIconPolicy.normalizeUrl("https://qmdm.qrity.kz/" + "a".repeat(1100)));
        assertNull(AppIconPolicy.normalizeUrl(null));
        assertNull(AppIconPolicy.normalizeUrl("  "));
        // Управляющие символы удаляются так же, как в названии ярлыка: ссылка, вставленная
        // из буфера обмена с переносом строки, становится рабочим адресом.
        assertEquals("https://qmdm.qrity.kz/icon.png",
                AppIconPolicy.normalizeUrl("https://qmdm.qrity.kz/i\ncon.png"));
    }
}
