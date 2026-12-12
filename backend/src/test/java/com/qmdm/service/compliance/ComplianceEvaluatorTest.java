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
 *   <li>USB: требование «запрещать USB-накопители» проверяет <b>факт блокировки</b> на устройстве
 *       (состояние применённой политики `configurations.usb_storage`), а не legacy-флаг
 *       `usb_mass_storage_enabled` из снимка — иначе получается ложное «соответствует»;</li>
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
    @DisplayName("USB запрещён политикой, но на устройстве НЕ заблокирован → USB_STORAGE_ENABLED")
    void usbStorageForbiddenButNotBlockedIsViolation() {
        CompliancePolicyDto p = enabledPolicy();
        p.setForbidUsbStorage(true);

        // false = блокировка USB не включена (конфигурация разрешает USB) → требование не выполнено
        assertTrue(ComplianceEvaluator.evaluate(p, state(30, null, null, null, false, null, NOW), NOW)
                .getViolations().contains(ComplianceEvaluator.VIOLATION_USB_STORAGE_ENABLED));
        // null (о блокировке ничего не известно) — тоже невыполненное требование
        assertTrue(ComplianceEvaluator.evaluate(p, state(30, null, null, null, null, null, NOW), NOW)
                .getViolations().contains(ComplianceEvaluator.VIOLATION_USB_STORAGE_ENABLED));
    }

    @Test
    @DisplayName("USB запрещён и реально заблокирован → OK; требование не задано → OK (не проверяется)")
    void usbStorageBlockedIsOk() {
        CompliancePolicyDto p = enabledPolicy();
        p.setForbidUsbStorage(true);

        assertEquals(ComplianceEvaluator.STATUS_OK,
                ComplianceEvaluator.evaluate(p, state(30, null, null, null, true, null, NOW), NOW).getStatus(),
                "true = USB заблокирован на устройстве → требование выполнено");

        assertEquals(ComplianceEvaluator.STATUS_OK,
                ComplianceEvaluator.evaluate(enabledPolicy(), state(30, null, null, null, false, null, NOW), NOW)
                        .getStatus(),
                "незаданное требование не проверяется");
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

    // ================= Политики безопасности (G9) =================

    private static ComplianceEvaluator.DeviceState securityState(String encryption, Boolean vpnActive,
                                                                  Integer installedCa, Integer requiredCa,
                                                                  boolean hasReport) {
        return new ComplianceEvaluator.DeviceState(null, null, null, null, null, null, NOW,
                encryption, vpnActive, installedCa, requiredCa, hasReport);
    }

    @Test
    @DisplayName("G9: требование шифрования без отчёта → UNKNOWN (а не ложное нарушение)")
    void encryptionWithoutReportIsUnknown() {
        CompliancePolicyDto p = enabledPolicy();
        p.setRequireEncryption(true);

        ComplianceResult r = ComplianceEvaluator.evaluate(p, securityState(null, null, null, null, false), NOW);
        assertEquals(ComplianceEvaluator.STATUS_UNKNOWN, r.getStatus());
    }

    @Test
    @DisplayName("G9: шифрование выключено при требовании → ENCRYPTION_DISABLED")
    void encryptionDisabledIsViolation() {
        CompliancePolicyDto p = enabledPolicy();
        p.setRequireEncryption(true);

        ComplianceResult r = ComplianceEvaluator.evaluate(p,
                securityState("UNENCRYPTED", null, null, null, true), NOW);
        assertEquals(ComplianceEvaluator.STATUS_VIOLATION, r.getStatus());
        assertTrue(r.getViolations().contains(ComplianceEvaluator.VIOLATION_ENCRYPTION_DISABLED));
    }

    @Test
    @DisplayName("G9: шифрование включено → нарушения нет")
    void encryptionEnabledIsOk() {
        CompliancePolicyDto p = enabledPolicy();
        p.setRequireEncryption(true);

        ComplianceResult r = ComplianceEvaluator.evaluate(p,
                securityState("ENCRYPTED", null, null, null, true), NOW);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
    }

    @Test
    @DisplayName("G9: VPN не активен при требовании → VPN_NOT_ACTIVE")
    void vpnNotActiveIsViolation() {
        CompliancePolicyDto p = enabledPolicy();
        p.setRequireVpn(true);

        ComplianceResult r = ComplianceEvaluator.evaluate(p,
                securityState("ENCRYPTED", false, null, null, true), NOW);
        assertTrue(r.getViolations().contains(ComplianceEvaluator.VIOLATION_VPN_NOT_ACTIVE));
    }

    @Test
    @DisplayName("G9: установлено меньше CA, чем привязано → CERT_MISSING")
    void missingCertificatesIsViolation() {
        CompliancePolicyDto p = enabledPolicy();

        ComplianceResult r = ComplianceEvaluator.evaluate(p,
                securityState("ENCRYPTED", null, 1, 2, true), NOW);
        assertEquals(ComplianceEvaluator.STATUS_VIOLATION, r.getStatus());
        assertTrue(r.getViolations().contains(ComplianceEvaluator.VIOLATION_CERT_MISSING));
    }

    @Test
    @DisplayName("G9: требование CA не действует, если к конфигурации ничего не привязано")
    void noRequiredCertificatesMeansNoCheck() {
        CompliancePolicyDto p = enabledPolicy();

        ComplianceResult r = ComplianceEvaluator.evaluate(p,
                securityState("ENCRYPTED", null, 0, 0, true), NOW);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
    }

    // ================= Root / незащищённая сборка ОС =================

    /** Состояние «всё в порядке по G9» с заданным признаком root. */
    private static ComplianceEvaluator.DeviceState rootState(Boolean rooted) {
        return new ComplianceEvaluator.DeviceState(
                31, true, true, false, true, 80, NOW,
                "ENCRYPTED", true, 1, 1, true,
                null, null, null, rooted);
    }

    @Test
    @DisplayName("Root обнаружен → VIOLATION с кодом DEVICE_ROOTED (нарушение без выключателя)")
    void rootedDeviceIsViolation() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(), rootState(true), NOW);
        assertEquals(ComplianceEvaluator.STATUS_VIOLATION, r.getStatus());
        assertTrue(r.getViolations().contains(ComplianceEvaluator.VIOLATION_DEVICE_ROOTED));
    }

    @Test
    @DisplayName("rooted=false → нарушения DEVICE_ROOTED нет")
    void cleanDeviceHasNoRootViolation() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(), rootState(false), NOW);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
    }

    @Test
    @DisplayName("rooted=null (старый APK без поля) нарушением не считается — данных нет")
    void missingRootDataIsNotViolation() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(), rootState(null), NOW);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
    }

    // ============ P3: accessibility-мониторинг активен ============

    /** Состояние «всё в порядке» с заданным состоянием accessibility-сервиса (V50). */
    private static ComplianceEvaluator.DeviceState monitoringState(Boolean accessibilityEnabled) {
        return new ComplianceEvaluator.DeviceState(
                31, true, true, false, true, 80, NOW,
                "ENCRYPTED", true, 1, 1, true,
                null, null, null, false, accessibilityEnabled);
    }

    /** Включённая политика с требованием «мониторинг активен». */
    private static CompliancePolicyDto monitoringPolicy() {
        CompliancePolicyDto p = enabledPolicy();
        p.setRequireMonitoring(true);
        return p;
    }

    @Test
    @DisplayName("P3: требуется мониторинг, сервис выключен → VIOLATION MONITORING_INACTIVE")
    void monitoringInactiveWhenRequired() {
        ComplianceResult r = ComplianceEvaluator.evaluate(monitoringPolicy(), monitoringState(false), NOW);
        assertEquals(ComplianceEvaluator.STATUS_VIOLATION, r.getStatus());
        assertTrue(r.getViolations().contains(ComplianceEvaluator.VIOLATION_MONITORING_INACTIVE));
    }

    @Test
    @DisplayName("P3: требуется мониторинг, сервис включён → нарушения нет")
    void monitoringActiveIsOk() {
        ComplianceResult r = ComplianceEvaluator.evaluate(monitoringPolicy(), monitoringState(true), NOW);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
    }

    @Test
    @DisplayName("P3: нет данных о сервисе (старый APK) → нарушения нет («нет данных» ≠ «выключено»)")
    void monitoringMissingDataIsNotViolation() {
        ComplianceResult r = ComplianceEvaluator.evaluate(monitoringPolicy(), monitoringState(null), NOW);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
    }

    @Test
    @DisplayName("P3: требование не задано (blockUnlistedApps выключен) → выключенный сервис не нарушение")
    void monitoringNotRequiredMeansNoCheck() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(), monitoringState(false), NOW);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
    }
}
