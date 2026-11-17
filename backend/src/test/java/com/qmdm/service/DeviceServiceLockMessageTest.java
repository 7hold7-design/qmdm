package com.qmdm.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Тесты санитизации причины блокировки ({@code DeviceService.sanitizeLockMessage}).
 *
 * <p>Текст вводит администратор в панели → это недоверенный ввод, который попадает
 * на экран блокировки устройства и в колонку {@code devices.lock_message} (512 симв.).
 * Ожидаемые правила: trim → пустое в {@code null} → обрезка до 512.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeviceServiceLockMessageTest {

    @InjectMocks
    private DeviceService service;

    private String sanitize(String raw) {
        try {
            Method m = DeviceService.class.getDeclaredMethod("sanitizeLockMessage", String.class);
            m.setAccessible(true);
            return (String) m.invoke(service, raw);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("null и пустое => null")
    void blankBecomesNull() {
        assertNull(sanitize(null));
        assertNull(sanitize(""));
        assertNull(sanitize("    \t\n"));
    }

    @Test
    @DisplayName("Пробелы вокруг текста обрезаются")
    void trimmed() {
        assertEquals("Устройство не сдано", sanitize("   Устройство не сдано  "));
    }

    @Test
    @DisplayName("Текст длиннее 512 символов обрезается до 512")
    void truncatedTo512() {
        String longText = "x".repeat(600);
        String result = sanitize(longText);

        assertEquals(512, result.length());
        assertEquals(longText.substring(0, 512), result);
    }

    @Test
    @DisplayName("Текст длиной ровно 512 не меняется")
    void exactly512Kept() {
        String text = "y".repeat(512);
        assertEquals(text, sanitize(text));
    }

    @Test
    @DisplayName("Кириллица и разметка сохраняются как текст (экранирование — задача UI)")
    void unicodePreserved() {
        String text = "Смена не закрыта <script>alert(1)</script>";
        assertEquals(text, sanitize(text));
    }
}
