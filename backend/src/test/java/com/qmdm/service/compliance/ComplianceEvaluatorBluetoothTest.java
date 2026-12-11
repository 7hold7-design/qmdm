package com.qmdm.service.compliance;

import com.qmdm.dto.compliance.CompliancePolicyDto;
import com.qmdm.dto.compliance.ComplianceResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты compliance-проверки Bluetooth allowlist (V43, {@code BLUETOOTH_UNEXPECTED_DEVICE}).
 *
 * <p>Проверка действует, когда в конфигурации включён режим allowlist. Сравнение — по MAC;
 * нет отчёта устройства о безопасности → {@code UNKNOWN} (оценить нельзя), а не ложное нарушение.
 */
class ComplianceEvaluatorBluetoothTest {

    private CompliancePolicyDto enabledPolicy() {
        CompliancePolicyDto p = new CompliancePolicyDto();
        p.setEnabled(true);
        return p;
    }

    private ComplianceEvaluator.DeviceState state(boolean hasReport, Boolean enforced,
                                                  List<String> allowed, List<String> bonded) {
        return new ComplianceEvaluator.DeviceState(
                null, null, null, null, null, null, null,
                null, null, null, null, hasReport,
                enforced, allowed, bonded, null);
    }

    @Test
    @DisplayName("Сопряжённые только из allowlist → без нарушений (регистр не важен)")
    void allowedOnlyOk() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(),
                state(true, true,
                        List.of("aa:bb:cc:dd:ee:ff"),
                        List.of("AA:BB:CC:DD:EE:FF")),
                LocalDateTime.now());
        assertNotNull(r);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
        assertTrue(r.getViolations().isEmpty());
    }

    @Test
    @DisplayName("Сопряжено устройство вне allowlist → BLUETOOTH_UNEXPECTED_DEVICE")
    void unexpectedDeviceViolation() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(),
                state(true, true,
                        List.of("AA:BB:CC:DD:EE:FF"),
                        List.of("AA:BB:CC:DD:EE:FF", "11:22:33:44:55:66")),
                LocalDateTime.now());
        assertNotNull(r);
        assertEquals(ComplianceEvaluator.STATUS_VIOLATION, r.getStatus());
        assertTrue(r.getViolations().contains(
                ComplianceEvaluator.VIOLATION_BLUETOOTH_UNEXPECTED_DEVICE));
    }

    @Test
    @DisplayName("Строгий режим: пустой allowlist + сопряжённое устройство → нарушение")
    void strictEmptyAllowlist() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(),
                state(true, true, List.of(), List.of("AA:BB:CC:DD:EE:FF")),
                LocalDateTime.now());
        assertNotNull(r);
        assertTrue(r.getViolations().contains(
                ComplianceEvaluator.VIOLATION_BLUETOOTH_UNEXPECTED_DEVICE));
    }

    @Test
    @DisplayName("Нет отчёта устройства → UNKNOWN (оценить нельзя)")
    void noReportUnknown() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(),
                state(false, true, List.of("AA:BB:CC:DD:EE:FF"), List.of()),
                LocalDateTime.now());
        assertNotNull(r);
        assertEquals(ComplianceEvaluator.STATUS_UNKNOWN, r.getStatus());
    }

    @Test
    @DisplayName("Режим allowlist выключен → проверка не применяется")
    void disabledNoCheck() {
        ComplianceResult r = ComplianceEvaluator.evaluate(enabledPolicy(),
                state(true, false, List.of(),
                        List.of("AA:BB:CC:DD:EE:FF", "11:22:33:44:55:66")),
                LocalDateTime.now());
        assertNotNull(r);
        assertEquals(ComplianceEvaluator.STATUS_OK, r.getStatus());
        assertFalse(r.getViolations().contains(
                ComplianceEvaluator.VIOLATION_BLUETOOTH_UNEXPECTED_DEVICE));
    }
}
