package com.qmdm.service.restriction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты нормализации Bluetooth allowlist ({@link BluetoothAllowlist}).
 *
 * <p>Недоверенный ввод: по этим MAC клиент вызывает {@code createBond()}, поэтому формат
 * обязан быть строгим, а невалидные строки — отбрасываться (иначе сопряжение молча не сработает).
 */
class BluetoothAllowlistTest {

    @Test
    @DisplayName("MAC: валидный распознаётся, невалидный — нет")
    void macValidation() {
        assertTrue(BluetoothAllowlist.isValidMac("aa:bb:cc:dd:ee:ff"));
        assertTrue(BluetoothAllowlist.isValidMac("AA:BB:CC:DD:EE:FF"));
        assertFalse(BluetoothAllowlist.isValidMac("aa-bb-cc-dd-ee-ff"));
        assertFalse(BluetoothAllowlist.isValidMac("aa:bb:cc:dd:ee"));
        assertFalse(BluetoothAllowlist.isValidMac("gg:bb:cc:dd:ee:ff"));
        assertFalse(BluetoothAllowlist.isValidMac(null));
    }

    @Test
    @DisplayName("normalize: метка|MAC, верхний регистр, дедуп по MAC, отсев невалидных")
    void normalize() {
        String raw = "Сканер|aa:bb:cc:dd:ee:ff\n"
                + "Принтер|11:22:33:44:55:66\n"
                + "дубль|AA:BB:CC:DD:EE:FF\n"          // дубль по MAC → отброшен
                + "битый|xx:yy\n"                       // невалидный MAC → отброшен
                + "11:22:33:44:55:66\n";                // MAC без метки (дубль) → отброшен
        assertEquals("Сканер|AA:BB:CC:DD:EE:FF\nПринтер|11:22:33:44:55:66",
                BluetoothAllowlist.normalize(raw));
    }

    @Test
    @DisplayName("normalize: пусто/только невалидные => null")
    void normalizeEmpty() {
        assertNull(BluetoothAllowlist.normalize(null));
        assertNull(BluetoothAllowlist.normalize("   "));
        assertNull(BluetoothAllowlist.normalize("битый|nope\nбез-mac"));
    }

    @Test
    @DisplayName("macs(): канонические MAC для compliance (порядок и регистр)")
    void macs() {
        assertEquals(List.of("AA:BB:CC:DD:EE:FF"),
                BluetoothAllowlist.macs("Сканер|aa:bb:cc:dd:ee:ff"));
        assertTrue(BluetoothAllowlist.macs(null).isEmpty());
    }

    @Test
    @DisplayName("rejectedCount считает невалидные строки (для диагностического лога)")
    void rejectedCount() {
        assertEquals(2, BluetoothAllowlist.rejectedCount(
                "ok|aa:bb:cc:dd:ee:ff\nbad1\nbad2\n"));
        assertEquals(0, BluetoothAllowlist.rejectedCount(null));
    }

    @Test
    @DisplayName("Лимит записей соблюдается")
    void maxEntries() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < BluetoothAllowlist.MAX_ENTRIES + 10; i++) {
            sb.append(String.format("d%02d|%02X:00:00:00:00:00%n", i, i & 0xFF));
        }
        assertEquals(BluetoothAllowlist.MAX_ENTRIES,
                BluetoothAllowlist.parse(sb.toString()).size());
    }
}
