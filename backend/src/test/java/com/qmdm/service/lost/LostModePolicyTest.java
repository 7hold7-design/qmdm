package com.qmdm.service.lost;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JVM-тесты чистой логики режима «Потеряно».
 *
 * <p>Проверяют недоверенный ввод (управляющие символы, длины), обязательность хотя бы одного
 * контакта, клампинг TTL и маскирование в логах ({@code 04-security-mdm.md} §1.2).
 */
class LostModePolicyTest {

    @Test
    @DisplayName("sanitizeText: управляющие символы удаляются, перевод строки сохраняется, длина обрезается")
    void sanitizeText() {
        assertEquals("Верните устройство", LostModePolicy.sanitizeText("  Верните\u0000 устройство  ", 500));
        assertEquals("Строка1\nСтрока2", LostModePolicy.sanitizeText("Строка1\nСтрока2", 500));
        assertNull(LostModePolicy.sanitizeText("   ", 500));
        assertNull(LostModePolicy.sanitizeText(null, 500));
        String longText = "a".repeat(600);
        assertEquals(500, LostModePolicy.sanitizeText(longText, 500).length());
    }

    @Test
    @DisplayName("sanitizeContact: перевод строки заменяется пробелом")
    void sanitizeContact() {
        assertEquals("+7 700 000 0000", LostModePolicy.sanitizeContact("+7\n700 000 0000", 64));
        assertNull(LostModePolicy.sanitizeContact("\t\t", 64));
    }

    @Test
    @DisplayName("hasContact: хотя бы один контакт обязателен")
    void hasContact() {
        assertTrue(LostModePolicy.hasContact("+77000000000", null));
        assertTrue(LostModePolicy.hasContact(null, "return@company.kz"));
        assertTrue(LostModePolicy.hasContact("+77000000000", "return@company.kz"));
        assertFalse(LostModePolicy.hasContact(null, null));
        assertFalse(LostModePolicy.hasContact("   ", "  "));
    }

    @Test
    @DisplayName("clampTtlHours: null/неположительное -> дефолт, ниже минимума -> MIN, выше максимума -> MAX")
    void clampTtlHours() {
        assertEquals(LostModePolicy.DEFAULT_TTL_HOURS, LostModePolicy.clampTtlHours(null));
        // null/0/отрицательное трактуется как «не задано» -> дефолт (7 суток), а не минимум.
        assertEquals(LostModePolicy.DEFAULT_TTL_HOURS, LostModePolicy.clampTtlHours(0));
        assertEquals(LostModePolicy.DEFAULT_TTL_HOURS, LostModePolicy.clampTtlHours(-5));
        assertEquals(1, LostModePolicy.clampTtlHours(1));
        assertEquals(240, LostModePolicy.clampTtlHours(240));
        assertEquals(720, LostModePolicy.clampTtlHours(9999));
    }

    @Test
    @DisplayName("describeForLog: без текста сообщения и без значений контактов")
    void describeForLogHasNoSecrets() {
        String described = LostModePolicy.describeForLog(true, "Секретный текст", "+77000000000", "a@b.kz");
        assertFalse(described.contains("Секретный текст"), "текст сообщения не должен попадать в лог");
        assertFalse(described.contains("+77000000000"), "телефон не должен попадать в лог");
        assertFalse(described.contains("a@b.kz"), "email не должен попадать в лог");
        assertTrue(described.contains("messageLength=" + "Секретный текст".length()));
        assertTrue(described.contains("hasPhone=true"));
        assertTrue(described.contains("hasEmail=true"));
    }
}
