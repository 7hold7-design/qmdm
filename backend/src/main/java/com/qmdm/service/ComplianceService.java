package com.qmdm.service;

import com.qmdm.dto.compliance.CompliancePolicyDto;
import com.qmdm.dto.compliance.ComplianceResult;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceDetailedInfo;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.ConfigurationCertificateRepository;
import com.qmdm.repository.DeviceDetailedInfoRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.compliance.ComplianceEvaluator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Оценка соответствия устройств требованиям политики (B1.1).
 *
 * <p>Собирает снимок состояния устройства из УЖЕ имеющихся данных
 * ({@code devices.api_level}, последний {@code device_detailed_info},
 * {@code devices.last_seen}), применяет {@link ComplianceEvaluator} и записывает
 * результат в {@code devices} (денормализация — список устройств фильтруется
 * и сортируется по статусу без пересчёта).
 *
 * <p><b>Когда вызывается:</b> при приёме detailed info, enrollment,
 * смене конфигурации устройства и ночным {@code ComplianceEvaluationJob}
 * (последний ловит «устаревание» — устройство давно не выходило на связь).
 *
 * <p><b>Секретов не пишет</b> — только коды нарушений ({@code 04-security-mdm.md} §7).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ComplianceService {

    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;
    /** Эффективные серверные значения (конфигурация + профили) — политика оценки. */
    private final com.qmdm.service.profile.DevicePolicyService devicePolicyService;
    private final DeviceDetailedInfoRepository deviceDetailedInfoRepository;
    /** Привязки CA-сертификатов (G9): сколько CA требует конфигурация устройства. */
    private final ConfigurationCertificateRepository configurationCertificateRepository;
    /** Событие «устройство изменилось» — карточка/список обновляются мгновенно (SSE). */
    private final DomainEventPublisher eventPublisher;

    /**
     * Оценивает одно устройство и записывает результат.
     *
     * <p>Если политика выключена — статус сбрасывается в {@code null}
     * (иначе в UI осталась бы «оценка по старой политике»).
     *
     * @return результат оценки или {@code null}, если политика не применяется
     */
    @Transactional
    public ComplianceResult evaluateAndSave(Device device) {
        CompliancePolicyDto policy = buildPolicyForDevice(device);
        ComplianceEvaluator.DeviceState state = buildState(device);
        ComplianceResult result = ComplianceEvaluator.evaluate(policy, state, LocalDateTime.now());

        if (result == null) {
            // Политика выключена/не задана: снимаем прежнюю оценку, чтобы не показывать устаревшую.
            if (device.getComplianceStatus() != null) {
                device.setComplianceStatus(null);
                device.setComplianceViolations(null);
                device.setComplianceCheckedAt(null);
                deviceRepository.save(device);
            }
            return null;
        }

        device.setComplianceStatus(result.getStatus());
        device.setComplianceViolations(result.violationsAsString());
        device.setComplianceCheckedAt(result.getCheckedAt());
        deviceRepository.save(device);
        return result;
    }

    /**
     * Пересчитывает соответствие всех устройств (ночной джоб).
     *
     * <p>Ловит то, что не видно в момент приёма данных: устройство давно не выходило
     * на связь ({@code STALE}) или изменилась политика конфигурации.
     *
     * @return число устройств, у которых статус изменился (для лога/метрики)
     */
    @Transactional
    public int reevaluateAll() {
        List<Device> devices = deviceRepository.findAll();
        int changed = 0;
        int evaluated = 0;

        for (Device device : devices) {
            String before = device.getComplianceStatus();
            ComplianceResult result = evaluateAndSaveQuiet(device);
            String after = device.getComplianceStatus();

            if (result != null) evaluated++;
            if (!java.util.Objects.equals(before, after)) {
                changed++;
                eventPublisher.deviceUpdated(device.getDeviceId());
            }
        }

        log.info("Compliance re-evaluation: {} devices evaluated, {} statuses changed",
                 evaluated, changed);
        return changed;
    }

    /**
     * Пересчитывает соответствие устройств одной конфигурации.
     *
     * <p>Вызывается после изменения политики: администратор поменял требования —
     * оценки всех устройств этой конфигурации должны обновиться немедленно,
     * а не ждать ночного джоба.
     *
     * @return число устройств, у которых статус изменился
     */
    @Transactional
    public int reevaluateForConfiguration(String configurationId) {
        if (configurationId == null) return 0;
        List<Device> devices = deviceRepository.findAllByConfigurationId(configurationId);
        int changed = 0;
        for (Device device : devices) {
            String before = device.getComplianceStatus();
            ComplianceResult result = evaluateAndSaveQuiet(device);
            if (result != null && !java.util.Objects.equals(before, device.getComplianceStatus())) {
                changed++;
                eventPublisher.deviceUpdated(device.getDeviceId());
            }
        }
        if (changed > 0) {
            log.info("Compliance re-evaluated for configuration {}: {} statuses changed",
                     configurationId, changed);
        }
        return changed;
    }

    /** Оценка без публикации события и без лишних логов — для массового пересчёта. */
    private ComplianceResult evaluateAndSaveQuiet(Device device) {
        CompliancePolicyDto policy = buildPolicyForDevice(device);
        ComplianceEvaluator.DeviceState state = buildState(device);
        ComplianceResult result = ComplianceEvaluator.evaluate(policy, state, LocalDateTime.now());

        if (result == null) {
            device.setComplianceStatus(null);
            device.setComplianceViolations(null);
            device.setComplianceCheckedAt(null);
        } else {
            device.setComplianceStatus(result.getStatus());
            device.setComplianceViolations(result.violationsAsString());
            device.setComplianceCheckedAt(result.getCheckedAt());
        }
        deviceRepository.save(device);
        return result;
    }

    // ================= Сборка входных данных =================

    /**
     * Политика конфигурации устройства. Нет конфигурации или политика выключена —
     * оценка не применяется ({@code null}).
     */
    private CompliancePolicyDto buildPolicyForDevice(Device device) {
        // Политика читается из ЭФФЕКТИВНЫХ значений (конфигурация + профили): иначе профиль,
        // включивший, например, «запрет приложений вне списка», не был бы виден оценке
        // (панель показывала бы одно, устройство делало другое).
        return toPolicy(devicePolicyService.effective(device));
    }

    /** Переносит поля политики из эффективных значений устройства в DTO. */
    public CompliancePolicyDto toPolicy(com.qmdm.service.profile.ServerPolicyView view) {
        CompliancePolicyDto dto = new CompliancePolicyDto();
        dto.setEnabled(view.complianceEnabled());
        dto.setMinApiLevel(view.complianceMinApiLevel());
        dto.setRequireGps(view.complianceRequireGps());
        dto.setRequireWifi(view.complianceRequireWifi());
        dto.setForbidBluetooth(view.complianceForbidBluetooth());
        dto.setForbidUsbStorage(view.complianceForbidUsbStorage());
        dto.setMinBatteryLevel(view.complianceMinBatteryLevel());
        dto.setMaxStaleHours(view.complianceMaxStaleHours());
        // G9: требования безопасности. VPN-требование действует, если включён always-on VPN.
        dto.setRequireEncryption(view.requireEncryption());
        dto.setRequireVpn(view.requireVpn());
        // P3: требование «мониторинг активен» выводится из запрета приложений вне списка —
        // именно он опирается на accessibility-сервис (контроль foreground + снимок экрана).
        dto.setRequireMonitoring(view.blockUnlistedApps());
        return dto;
    }

    /** Политика «как в конфигурации» (без профилей) — для административных нужд и тестов. */
    public CompliancePolicyDto toPolicy(Configuration c) {
        CompliancePolicyDto dto = new CompliancePolicyDto();
        dto.setEnabled(Boolean.TRUE.equals(c.getComplianceEnabled()));
        dto.setMinApiLevel(c.getComplianceMinApiLevel());
        dto.setRequireGps(Boolean.TRUE.equals(c.getComplianceRequireGps()));
        dto.setRequireWifi(Boolean.TRUE.equals(c.getComplianceRequireWifi()));
        dto.setForbidBluetooth(Boolean.TRUE.equals(c.getComplianceForbidBluetooth()));
        dto.setForbidUsbStorage(Boolean.TRUE.equals(c.getComplianceForbidUsbStorage()));
        dto.setMinBatteryLevel(c.getComplianceMinBatteryLevel());
        dto.setMaxStaleHours(c.getComplianceMaxStaleHours());
        // G9: требования безопасности. VPN-требование действует, если включён always-on VPN.
        dto.setRequireEncryption(Boolean.TRUE.equals(c.getRequireEncryption()));
        dto.setRequireVpn(Boolean.TRUE.equals(c.getVpnEnabled()) && Boolean.TRUE.equals(c.getVpnAlwaysOn()));
        // P3: требование «мониторинг активен» выводится из запрета приложений вне списка —
        // именно он опирается на accessibility-сервис (контроль foreground + снимок экрана).
        dto.setRequireMonitoring(Boolean.TRUE.equals(c.getBlockUnlistedApps()));
        return dto;
    }

    /**
     * Снимок состояния устройства для оценки.
     *
     * <p>Флаги GPS/Wi-Fi/Bluetooth/заряд берутся из <b>последнего</b> detailed info
     * (данные устройства недоверенные, но значения приведены к {@code Boolean} и
     * используются только для сравнения).
     *
     * <p>{@code usbStorageBlocked} берётся <b>не</b> из снимка, а из применённой политики
     * ({@code configurations.usb_storage} = «Блокировка USB диска»): требование
     * «запрещать USB-накопители» выполнимо только тогда, когда клиент реально накладывает
     * {@code DISALLOW_USB_FILE_TRANSFER} + {@code DISALLOW_MOUNT_PHYSICAL_MEDIA}.
     * Legacy-флаг {@code usb_mass_storage_enabled} из detailed info для оценки не годится:
     * он не отражает ни подключение накопителя, ни блокировку (проверено на проде).
     */
    private ComplianceEvaluator.DeviceState buildState(Device device) {
        Integer batteryLevel = null;
        Boolean gps = null;
        Boolean wifi = null;
        Boolean bluetooth = null;

        Optional<DeviceDetailedInfo> info =
                deviceDetailedInfoRepository.findFirstByDeviceIdOrderByTsDesc(device.getDeviceId());
        if (info.isPresent()) {
            DeviceDetailedInfo i = info.get();
            batteryLevel = i.getBatteryLevel();
            gps = i.getGpsEnabled();
            wifi = i.getWifiEnabled();
            bluetooth = i.getBluetooth();
            // i.getUsbStorage() сознательно не используется — см. javadoc выше.
        }

        // Конфигурацию берём из того же персистентного контекста — повторный findById
        // обслуживается кэшем первого уровня (лишнего SQL нет).
        // usbStorageBlocked: ЭФФЕКТИВНЫЕ ограничения реально запрещают USB («Блокировка USB диска»,
        // в том числе через профиль). null — блокировка не применяется/неизвестна → требование
        // считать невыполненным.
        com.qmdm.service.profile.ServerPolicyView policy = devicePolicyService.effective(device);
        Boolean usbStorageBlocked = policy.usbStorageBlocked();
        Boolean bluetoothAllowlistEnforced = policy.bluetoothEnforceAllowlist();
        List<String> allowedBluetoothDevices = policy.allowedBluetoothDevices();

        // Сопряжённые Bluetooth-устройства (V43): CSV из отчёта → список для сверки с allowlist.
        List<String> bondedBluetooth = null;
        if (device.getSecurityBondedBluetooth() != null
                && !device.getSecurityBondedBluetooth().isBlank()) {
            bondedBluetooth = new java.util.ArrayList<>();
            for (String mac : device.getSecurityBondedBluetooth().split(",")) {
                String v = mac.trim();
                if (!v.isEmpty()) {
                    bondedBluetooth.add(v);
                }
            }
        }

        return new ComplianceEvaluator.DeviceState(
                device.getApiLevel(),
                gps,
                wifi,
                bluetooth,
                usbStorageBlocked,
                batteryLevel,
                device.getLastSeen(),
                device.getSecurityEncryptionStatus(),
                device.getSecurityVpnActive(),
                device.getSecurityCaCount(),
                requiredCaCountForDevice(device),
                device.getSecurityReportedAt() != null,
                bluetoothAllowlistEnforced,
                allowedBluetoothDevices,
                bondedBluetooth,
                device.getSecurityRooted(),
                device.getSecurityAccessibilityEnabled());
    }

    /**
     * Сколько CA-сертификатов привязано к конфигурации устройства (G9).
     * {@code 0} — требование установки сертификатов не действует.
     */
    private int requiredCaCountForDevice(Device device) {
        if (device.getConfigurationId() == null) return 0;
        return (int) configurationCertificateRepository.countByConfigurationId(device.getConfigurationId());
    }
}


