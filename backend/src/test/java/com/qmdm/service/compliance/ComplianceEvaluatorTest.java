package com.qmdm.service.compliance;

import com.qmdm.dto.compliance.CompliancePolicyDto;
import com.qmdm.dto.compliance.ComplianceResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты оценки соответствия политике ({@link ComplianceEvaluator}) — ядро B1.1.
 *
 * <p>Критичные инварианты (цена ошибки — ложное обвинение всего парка или пропуск нарушения):
 * <ul>
 *   <li>незаданное требование <b>не проверяется</b> (политика по умолчанию не создаёт нарушений);</li>
 *   <li>выключенная политика → {@code null} (оценка не применяется);</li>
 *   <li>отсутствие данных ≠ «всё хорошо»: при заданном {@code minApiLevel} без данных → {@code UNKNOWN};</li>
 *   <li>для флагов отсутствие данных не превращается в нарушение (устройство могло не прислать снимок);</li>
 *   <li>устаревание ({@code STALE}) считается по порогу в часах, {@code lastSeen = null} — нарушение.</li>
 * </ul>
 */
class ComplianceEvaluatorTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 16, 12, 0);

    private static CompliancePolicyDto enabledPolicy() {
        CompliancePolicyDto p = new CompliancePolicyDto();
        p.setEnabled(true);
        return p;
    }

    private static ComplianceEvaluator.DeviceState state(Integer apiLevel, Boolean gps, Boolean wifi,
                                                         Boolean bluetooth, Boolean usb,
                                                         Integer battery, LocalDateTime lastSeen) {
        return new ComplianceEvaluator.DeviceState(apiLevel, gps, wifi, bluetooth, usb, battery, lastSeen);
    }

    // ================= Границы применения политики =================

    @Test
    @DisplayName("Политика null/выключена → null: оценка не применяется (статус сбрасывается)")
    void disabledPolicyReturnsNull() {
        assertNull(ComplianceEvaluator.evaluate(null, state(30, true, true, false, false, 50, NOW), NOW));
        assertNull(ComplianceEvaluator.evaluate(new CompliancePolicyDto(),
                state(30, true, true, false, false, 50, NOW), NOW),
                "enabled=null трактуется как «выключено»");
    }

    @Test
    @DisplayName("Пустая включённая политика: требований нет → OK (а не UNKNOWN)")
    void emptyEnabledPolicyIsOk() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(),
                state(null, null, null, null, null, null, null), NOW);

        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
        assertTrue(r.getViolations().isEmpty());
    }

    // ================= API level =================

    @Test
    @DisplayName("API level ниже минимума → нарушение MIN_API_LEVEL")
    void apiLevelBelowMinimum() {
        CompliancePolicyDto p = enabledPolicy();
        p.setMinApiLevel(26);

        ComplianceResult r = ComplianceEvaluator.evaluate(p, state(23, null, null, null, null, null, NOW), NOW);

        assertEquals(ComplianceEvaluator.STATUS_VIOLATION, r.getStatus());
        assertTrue(r.getViolations().contains(ComplianceEvaluator.VIOLATION_MIN_API_LEVEL));
    }

    @Test
    @DisplayName("API level равен минимуму → OK (граница включается, не строгое «больше»)")
    void apiLevelAtMinimumIsOk() {
        CompliancePolicyDto p = enabledPolicy();
        p.setMinApiLevel(26);

        ComplianceResult r = ComplianceEvaluator.evaluate(p, state(26, null, null, null, null, null, NOW), NOW);

        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
    }

    @Test
    @DisplayName("API level задан, но данных нет → UNKNOWN (данных недостаточно, это не «безопасно»)")
    void apiLevelUnknownData() {
        CompliancePolicyDto p = enabledPolicy();
        p.setMinApiLevel(26);

        ComplianceResult r = ComplianceEvaluator.evaluate(p, state(null, null, null, null, null, null, NOW), NOW);

        assertEquals(ComplianceEvaluator.STATUS_UNKNOWN, r.getStatus());
        assertTrue(r.getViolations().isEmpty());
    }

    // ================= Флаги: отсутствие данных не винит устройство =================

    @Test
    @DisplayName("GPS требуется и выключен → GPS_DISABLED; данных нет → нарушения нет")
    void gpsRequirement() {
        CompliancePolicyDto p = enabledPolicy();
        p.setRequireGps(true);

        ComplianceResult off = ComplianceEvaluator.evaluate(p, state(30, false, null, null, null, null, NOW), NOW);
        assertEquals(ComplianceEvaluator.STATUS_VIOLATION, off.getStatus());
        assertTrue(off.getViolations().contains(ComplianceEvaluator.VIOLATION_GPS_DISABLED));

        ComplianceResult unknown = ComplianceEvaluator.evaluate(p, state(30, null, null, null, null, null, NOW), NOW);
        assertEquals(ComplianceEvaluator.STATUS_OK, unknown.getStatus(),
                "устройство не присылало detailed info — винить не за что");
    }

    @Test
    @DisplayName("Wi-Fi требуется и выключен → WIFI_DISABLED")
    void wifiRequirement() {
        CompliancePolicyDto p = enabledPolicy();
        p.setRequireWifi(true);

        ComplianceResult r = ComplianceEvaluator.evaluate(p, state(30, null, false, null, null, null, NOW), NOW);

        assertTrue(r.getViolations().contains(ComplianceEvaluator.VIOLATION_WIFI_DISABLED));
    }

    @Test
    @DisplayName("Bluetooth запрещён и включён → BLUETOOTH_ENABLED; выключен → OK")
    void bluetoothForbidden() {
        CompliancePolicyDto p = enabledPolicy();
        p.setForbidBluetooth(true);

        assertTrue(ComplianceEvaluator.evaluate(p, state(30, null, null, true, null, null, NOW), NOW)
                .getViolations().contains(ComplianceEvaluator.VIOLATION_BLUETOOTH_ENABLED));
        assertEquals(ComplianceEvaluator.STATUS_OK,
                ComplianceEvaluator.evaluate(p, state(30, null, null, false, null, null, NOW), NOW).getStatus());
    }

    @Test
    @DisplayName("USB-накопитель запрещён и подключён → USB_STORAGE_ENABLED")
    void usbStorageForbidden() {
        CompliancePolicyDto p = enabledPolicy();
        p.setForbidUsbStorage(true);

        assertTrue(ComplianceEvaluator.evaluate(p, state(30, null, null, null, true, null, NOW), NOW)
                .getViolations().contains(ComplianceEvaluator.VIOLATION_USB_STORAGE_ENABLED));
    }

    // ================= Батарея =================

    @Test
    @DisplayName("Заряд ниже минимума → LOW_BATTERY; данных о заряде нет → не виним")
    void batteryRequirement() {
        CompliancePolicyDto p = enabledPolicy();
        p.setMinBatteryLevel(20);

        assertTrue(ComplianceEvaluator.evaluate(p, state(30, null, null, null, null, 15, NOW), NOW)
                .getViolations().contains(ComplianceEvaluator.VIOLATION_LOW_BATTERY));
        assertEquals(ComplianceEvaluator.STATUS_OK,
                ComplianceEvaluator.evaluate(p, state(30, null, null, null, null, null, NOW), NOW).getStatus());
    }

    // ================= Устаревание =================

    @Test
    @DisplayName("STALE: связь дольше порога → нарушение; в пределах порога → OK; lastSeen=null → нарушение")
    void staleByLastSeen() {
        CompliancePolicyDto p = enabledPolicy();
        p.setMaxStaleHours(24);

        assertTrue(ComplianceEvaluator.evaluate(p, state(30, null, null, null, null, null,
                NOW.minusHours(48)), NOW).getViolations().contains(ComplianceEvaluator.VIOLATION_STALE));
        assertEquals(ComplianceEvaluator.STATUS_OK,
                ComplianceEvaluator.evaluate(p, state(30, null, null, null, null, null,
                        NOW.minusHours(2)), NOW).getStatus());
        assertTrue(ComplianceEvaluator.evaluate(p, state(30, null, null, null, null, null, null), NOW)
                .getViolations().contains(ComplianceEvaluator.VIOLATION_STALE),
                "нет данных о связи при заданном пороге — это нарушение");
    }

    @Test
    @DisplayName("Несколько нарушений собираются списком, статус VIOLATION")
    void multipleViolations() {
        CompliancePolicyDto p = enabledPolicy();
        p.setMinApiLevel(30);
        p.setRequireGps(true);
        p.setForbidBluetooth(true);

        ComplianceResult r = ComplianceEvaluator.evaluate(p, state(23, false, null, true, null, null, NOW), NOW);

        assertEquals(ComplianceEvaluator.STATUS_VIOLATION, r.getStatus());
        assertEquals(List.of(ComplianceEvaluator.VIOLATION_MIN_API_LEVEL,
                        ComplianceEvaluator.VIOLATION_GPS_DISABLED,
                        ComplianceEvaluator.VIOLATION_BLUETOOTH_ENABLED),
                r.getViolations());
    }

    @Test
    @DisplayName("violationsAsString: null при отсутствии нарушений, иначе CSV")
    void violationsAsStringFormat() {
        assertNull(new ComplianceResult(ComplianceEvaluator.STATUS_OK, List.of(), NOW).violationsAsString());
        assertEquals("A,B", new ComplianceResult(ComplianceEvaluator.STATUS_VIOLATION,
                List.of("A", "B"), NOW).violationsAsString());
    }
}
