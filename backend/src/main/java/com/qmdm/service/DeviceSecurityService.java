package com.qmdm.service;

import com.qmdm.dto.hmdm.DeviceSecurityReport;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Device;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Отчёт устройства о состоянии безопасности (G9).
 *
 * <p>Устройство сообщает, что реально применилось: статус шифрования, активность VPN,
 * число установленных CA. Данные — <b>недоверенные</b> ({@code 04-security-mdm.md} §2):
 * значения нормализуются к допустимому набору и ограничиваются по длине.
 *
 * <p><b>Секретов не содержит</b> — ни ключей, ни паролей, ни профиля VPN: только состояние
 * и счётчики. Именно поэтому отчёт может проходить через обычный контур {@code /rest/**}.
 *
 * <p>Результат пишется в {@code devices.security_*} (денормализация) и используется
 * compliance-оценкой. Переоценка соответствия запускается сразу — статус устройства
 * меняется без ожидания ночного джоба.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceSecurityService {

    /** Статусы шифрования, принимаемые от устройства (всё прочее → UNKNOWN). */
    private static final String ENC_ENCRYPTED = "ENCRYPTED";
    private static final String ENC_UNENCRYPTED = "UNENCRYPTED";
    private static final String ENC_UNKNOWN = "UNKNOWN";

    private static final int MAX_VPN_PACKAGE_LENGTH = 255;

    /** Предел числа сопряжённых Bluetooth-устройств в отчёте (защита от «залива»). */
    private static final int MAX_BONDED_BLUETOOTH = 128;

    /** Формат MAC (совпадает с {@code BluetoothAllowlist}). */
    private static final Pattern MAC_PATTERN =
            Pattern.compile("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$");

    private final DeviceRepository deviceRepository;
    private final DomainEventPublisher eventPublisher;
    /** Переоценка соответствия: статус безопасности мог изменить вердикт. */
    private final ComplianceService complianceService;

    /**
     * Сохраняет отчёт устройства.
     *
     * @param deviceNumber deviceId из пути (недоверенный — проверяется существование)
     * @return {@code true}, если устройство найдено и отчёт сохранён
     */
    @Transactional
    public boolean saveReport(String deviceNumber, DeviceSecurityReport report) {
        Device device = deviceRepository.findByDeviceId(deviceNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Устройство не найдено"));

        device.setSecurityEncryptionStatus(normalizeEncryption(report.getEncryptionStatus()));
        device.setSecurityVpnActive(Boolean.TRUE.equals(report.getVpnActive()));
        device.setSecurityVpnPackage(truncate(report.getVpnPackage(), MAX_VPN_PACKAGE_LENGTH));
        device.setSecurityCaCount(report.getCaCount() == null ? 0 : Math.max(0, report.getCaCount()));
        device.setSecurityBondedBluetooth(normalizeBonded(report.getBondedBluetoothDevices()));
        // Root / незащищённая сборка ОС: недоверенный ввод — верим только явному TRUE.
        // null (старый APK) сохраняем как null: «отчёта не было» ≠ «не рутован».
        device.setSecurityRooted(Boolean.TRUE.equals(report.getRooted()));
        // Статус TOTP — информационный факт: сохраняем как есть (null = «не сообщалось»),
        // чтобы панель отличала «нет данных» от «выключено» (V49, plan-device-totp-status.md).
        device.setSecurityTotpEnabled(report.getTotpEnabled());
        // Мониторинг (P3, V50): без accessibility-сервиса не работают ни blockUnlistedApps,
        // ни удалённый снимок экрана. Оба факта — как есть (null = «не сообщалось»), чтобы панель
        // отличала «нет данных» от «выключено» и видела причину («право не выдано»).
        device.setSecurityAccessibilityEnabled(report.getAccessibilityEnabled());
        device.setSecurityAccessibilityCanEnable(report.getAccessibilityCanEnable());
        device.setSecurityReportedAt(LocalDateTime.now());
        deviceRepository.save(device);

        // Политика могла не выполняться ранее — пересчитываем вердикт немедленно.
        complianceService.evaluateAndSave(device);
        eventPublisher.deviceUpdated(device.getDeviceId());

        log.info("Security report saved: device={} encryption={} vpnActive={} caCount={} rooted={} bondedBt={}",
                deviceNumber, device.getSecurityEncryptionStatus(),
                device.getSecurityVpnActive(), device.getSecurityCaCount(),
                device.getSecurityRooted(),
                device.getSecurityBondedBluetooth() == null ? 0
                        : device.getSecurityBondedBluetooth().split(",").length);
        return true;
    }

    /**
     * Нормализует MAC сопряжённых Bluetooth-устройств из отчёта (недоверенный ввод):
     * обрезка, верхний регистр, отсев невалидного формата, дедупликация, лимит.
     * {@code null}, если ничего валидного не осталось. В лог значения не пишутся.
     */
    private String normalizeBonded(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String m : raw) {
            if (m == null) {
                continue;
            }
            String v = m.trim().toUpperCase(Locale.ROOT);
            if (MAC_PATTERN.matcher(v).matches()) {
                set.add(v);
                if (set.size() >= MAX_BONDED_BLUETOOTH) {
                    break;
                }
            }
        }
        return set.isEmpty() ? null : String.join(",", set);
    }

    /** Приводит статус шифрования к допустимому набору (недоверенный ввод). */
    private String normalizeEncryption(String raw) {
        if (raw == null || raw.isBlank()) return ENC_UNKNOWN;
        String v = raw.trim().toUpperCase();
        return switch (v) {
            case ENC_ENCRYPTED, "ACTIVE", "ACTIVE_PER_USER" -> ENC_ENCRYPTED;
            case ENC_UNENCRYPTED, "INACTIVE" -> ENC_UNENCRYPTED;
            default -> ENC_UNKNOWN;
        };
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }
}
