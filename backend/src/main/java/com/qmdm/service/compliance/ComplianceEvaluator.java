package com.qmdm.service.compliance;

import com.qmdm.dto.compliance.CompliancePolicyDto;
import com.qmdm.dto.compliance.ComplianceResult;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Оценка соответствия устройства требованиям политики (B1.1).
 *
 * <p><b>Почему чистая функция.</b> Логика отвязана от Spring/БД: её можно
 * тестировать без моков и вызывать из любого контекста (HTTP-запрос, джоб, воркер).
 * Всё, что нужно — снимок состояния устройства.
 *
 * <p><b>Источник данных — существующие</b> (API level, detailed info, last_seen):
 * задача B1.1 даёт работающий инструмент без изменения Android-клиента. Точные
 * данные (шифрование, ADB, длина пароля) добавляются в B1.2 опциональными полями.
 *
 * <p><b>Семантика статусов:</b>
 * <ul>
 *   <li>{@link #STATUS_OK} — все применимые условия пройдены;</li>
 *   <li>{@link #STATUS_VIOLATION} — есть хотя бы одно нарушение;</li>
 *   <li>{@link #STATUS_UNKNOWN} — данных для оценки нет (устройство ещё не присылало
 *       detailed info и API level неизвестен) — это <b>не</b> «всё хорошо».</li>
 * </ul>
 *
 * <p><b>Незаданное требование не проверяется</b> ({@code null}/{@code false}):
 * политика по умолчанию не должна превращаться в нарушение у всего парка.
 */
public final class ComplianceEvaluator {

    /** Все применимые условия пройдены. */
    public static final String STATUS_OK = "OK";

    /** Есть хотя бы одно нарушение. */
    public static final String STATUS_VIOLATION = "VIOLATION";

    /** Данных для оценки недостаточно. */
    public static final String STATUS_UNKNOWN = "UNKNOWN";

    /** Android API level ниже требуемого. */
    public static final String VIOLATION_MIN_API_LEVEL = "MIN_API_LEVEL";
    /** GPS выключен, хотя политика его требует. */
    public static final String VIOLATION_GPS_DISABLED = "GPS_DISABLED";
    /** Wi-Fi выключен, хотя политика его требует. */
    public static final String VIOLATION_WIFI_DISABLED = "WIFI_DISABLED";
    /** Bluetooth включён, хотя политика его запрещает. */
    public static final String VIOLATION_BLUETOOTH_ENABLED = "BLUETOOTH_ENABLED";
    /** Обнаружено разрешённое USB-хранилище, хотя политика его запрещает. */
    public static final String VIOLATION_USB_STORAGE_ENABLED = "USB_STORAGE_ENABLED";
    /** Заряд батареи ниже минимального. */
    public static final String VIOLATION_LOW_BATTERY = "LOW_BATTERY";
    /** Устройство давно не выходило на связь. */
    public static final String VIOLATION_STALE = "STALE";
    /** Шифрование хранилища выключено, хотя политика его требует (G9). */
    public static final String VIOLATION_ENCRYPTION_DISABLED = "ENCRYPTION_DISABLED";
    /** VPN не активен, хотя политика требует always-on VPN (G9). */
    public static final String VIOLATION_VPN_NOT_ACTIVE = "VPN_NOT_ACTIVE";
    /** Установлено меньше CA-сертификатов, чем привязано к конфигурации (G9). */
    public static final String VIOLATION_CERT_MISSING = "CERT_MISSING";

    /** К устройству сопряжено Bluetooth-устройство вне allowlist конфигурации (V43). */
    public static final String VIOLATION_BLUETOOTH_UNEXPECTED_DEVICE = "BLUETOOTH_UNEXPECTED_DEVICE";

    /**
     * На устройстве обнаружен root или незащищённая (отладочная) сборка ОС.
     * Нарушение <b>без выключателя</b>: это факт компрометации, а не предпочтение администратора.
     */
    public static final String VIOLATION_DEVICE_ROOTED = "DEVICE_ROOTED";

    /**
     * Мониторинг неактивен: accessibility-сервис MDM выключен (P3, {@code plan-monitoring-inactive.md}),
     * поэтому не работают ни блокировка приложений вне списка, ни удалённый снимок экрана.
     * Выдаётся только когда конфигурация действительно опирается на мониторинг
     * ({@code blockUnlistedApps = true}); «нет данных» ({@code null}) — не нарушение.
     */
    public static final String VIOLATION_MONITORING_INACTIVE = "MONITORING_INACTIVE";

    private ComplianceEvaluator() {
        // Утилитарный класс — только статические методы.
    }

    /**
     * Снимок состояния устройства для оценки: поля, уже имеющиеся в БД.
     *
     * <p>{@code null} означает «данных нет»: там, где требование задано, это
     * <b>не</b> считается пройденным условием (для API level — {@code UNKNOWN},
     * для флагов — нарушение не фиксируется, чтобы не ложно винить устройство,
     * которое просто ещё не присылало detailed info).
     *
     * <p>Поля безопасности (G9) заполняются из {@code devices.security_*} — отчёта
     * устройства. {@code null} означает «отчёта не было»: требование шифрования/VPN
     * в этом случае даёт {@code UNKNOWN} (оценить нельзя), а не ложное нарушение.
     *
     * @param encryptionStatus статус шифрования из отчёта ({@code ENCRYPTED}/{@code UNENCRYPTED}/...)
     * @param vpnActive активен ли always-on VPN
     * @param installedCaCount сколько CA установлено на устройстве
     * @param requiredCaCount сколько CA привязано к конфигурации
     * @param hasSecurityReport был ли получен отчёт о безопасности
     * @param usbStorageBlocked запрещён ли USB на устройстве: конфигурация реально блокирует
     *        USB-хранилище ({@code configurations.usb_storage = true} — «Блокировка USB диска»,
     *        клиент накладывает {@code DISALLOW_USB_FILE_TRANSFER} +
     *        {@code DISALLOW_MOUNT_PHYSICAL_MEDIA}). Именно состояние применённой политики,
     *        а не legacy-флаг {@code usb_mass_storage_enabled} из снимка устройства: тот не
     *        отражает ни подключение накопителя, ни блокировку (после factory reset равен 0),
     *        из-за чего требование «запрещать USB-накопители» показывало «соответствует»
     *        на устройстве с разрешённым USB.
     */
    public record DeviceState(
            Integer apiLevel,
            Boolean gpsEnabled,
            Boolean wifiEnabled,
            Boolean bluetoothEnabled,
            Boolean usbStorageBlocked,
            Integer batteryLevel,
            LocalDateTime lastSeen,
            String encryptionStatus,
            Boolean vpnActive,
            Integer installedCaCount,
            Integer requiredCaCount,
            boolean hasSecurityReport,
            /** Включён ли режим Bluetooth allowlist ({@code null}/{@code false} — не проверяется). */
            Boolean bluetoothAllowlistEnforced,
            /** Разрешённые MAC (из allowlist конфигурации); пусто = строгий режим «ничего нельзя». */
            List<String> allowedBluetoothDevices,
            /** Фактически сопряжённые MAC из отчёта устройства; {@code null} — нет данных. */
            List<String> bondedBluetoothDevices,
            /** Обнаружен ли root/отладочная сборка ОС; {@code null} — отчёта с полем не было. */
            Boolean rooted,
            /**
             * Состояние accessibility-сервиса MDM из отчёта (V50); {@code null} — поля в отчёте
             * не было («нет данных» ≠ «выключено», ложное нарушение не выдаётся).
             */
            Boolean accessibilityEnabled
    ) {
        /**
         * Совместимый конструктор «без данных безопасности»: используется там, где
         * отчёт ещё не приходил (и в существующих тестах B1.1, чтобы их не менять).
         */
        public DeviceState(Integer apiLevel, Boolean gpsEnabled, Boolean wifiEnabled,
                           Boolean bluetoothEnabled, Boolean usbStorageBlocked,
                           Integer batteryLevel, LocalDateTime lastSeen) {
            this(apiLevel, gpsEnabled, wifiEnabled, bluetoothEnabled, usbStorageBlocked,
                    batteryLevel, lastSeen, null, null, null, null, false, null, null, null, null, null);
        }

        /**
         * Совместимый конструктор «без данных Bluetooth allowlist» (V43): сохранён прежний
         * набор из 12 полей (G9), новые поля allowlist — {@code null} (проверка не применяется).
         */
        public DeviceState(Integer apiLevel, Boolean gpsEnabled, Boolean wifiEnabled,
                           Boolean bluetoothEnabled, Boolean usbStorageBlocked,
                           Integer batteryLevel, LocalDateTime lastSeen,
                           String encryptionStatus, Boolean vpnActive,
                           Integer installedCaCount, Integer requiredCaCount,
                           boolean hasSecurityReport) {
            this(apiLevel, gpsEnabled, wifiEnabled, bluetoothEnabled, usbStorageBlocked,
                    batteryLevel, lastSeen, encryptionStatus, vpnActive,
                    installedCaCount, requiredCaCount, hasSecurityReport, null, null, null, null, null);
        }

        /**
         * Совместимый конструктор «без данных мониторинга» (P3): сохранён прежний набор из 16 полей
         * (G9 + Bluetooth allowlist + root), новый факт — {@code null} (проверка не применяется).
         * Нужен, чтобы существующие тесты не переписывать ради нового поля.
         */
        public DeviceState(Integer apiLevel, Boolean gpsEnabled, Boolean wifiEnabled,
                           Boolean bluetoothEnabled, Boolean usbStorageBlocked,
                           Integer batteryLevel, LocalDateTime lastSeen,
                           String encryptionStatus, Boolean vpnActive,
                           Integer installedCaCount, Integer requiredCaCount,
                           boolean hasSecurityReport,
                           Boolean bluetoothAllowlistEnforced,
                           List<String> allowedBluetoothDevices,
                           List<String> bondedBluetoothDevices,
                           Boolean rooted) {
            this(apiLevel, gpsEnabled, wifiEnabled, bluetoothEnabled, usbStorageBlocked,
                    batteryLevel, lastSeen, encryptionStatus, vpnActive,
                    installedCaCount, requiredCaCount, hasSecurityReport,
                    bluetoothAllowlistEnforced, allowedBluetoothDevices, bondedBluetoothDevices,
                    rooted, null);
        }
    }

    /**
     * Оценивает устройство по политике.
     *
     * @param policy политика конфигурации (может быть {@code null}/выключена)
     * @param state  снимок состояния устройства
     * @param now    момент оценки (передаётся явно — тестируемость без «магии времени»)
     * @return результат с кодами нарушений; {@code null}, если политика выключена
     *         (оценка не применяется — статус устройства сбрасывается)
     */
    public static ComplianceResult evaluate(CompliancePolicyDto policy, DeviceState state, LocalDateTime now) {
        if (policy == null || !Boolean.TRUE.equals(policy.getEnabled())) {
            return null;
        }

        List<String> violations = new ArrayList<>();

        // --- API level: требование задано, но данных нет → оценить нельзя ---
        if (policy.getMinApiLevel() != null) {
            if (state.apiLevel() == null) {
                return new ComplianceResult(STATUS_UNKNOWN, List.of(), now);
            }
            if (state.apiLevel() < policy.getMinApiLevel()) {
                violations.add(VIOLATION_MIN_API_LEVEL);
            }
        }

        // --- GPS включён (требуется) ---
        if (Boolean.TRUE.equals(policy.getRequireGps()) && Boolean.FALSE.equals(state.gpsEnabled())) {
            violations.add(VIOLATION_GPS_DISABLED);
        }

        // --- Wi-Fi включён (требуется) ---
        if (Boolean.TRUE.equals(policy.getRequireWifi()) && Boolean.FALSE.equals(state.wifiEnabled())) {
            violations.add(VIOLATION_WIFI_DISABLED);
        }

        // --- Bluetooth включён (запрещён) ---
        if (Boolean.TRUE.equals(policy.getForbidBluetooth()) && Boolean.TRUE.equals(state.bluetoothEnabled())) {
            violations.add(VIOLATION_BLUETOOTH_ENABLED);
        }

        // --- USB-хранилище: требование = «на устройстве USB ЗАПРЕЩЁН» (2026-11-30) ---
        // Критерий — состояние ПРИМЕНЁННОЙ политики (configurations.usb_storage = «Блокировка
        // USB диска»), а не legacy-флаг `usb_mass_storage_enabled` из detailed info.
        // Почему заменено: флаг не отражал ни подключение накопителя, ни факт блокировки
        // (на Android 12 после factory reset равен 0), поэтому при включённом требовании
        // «запрещать USB-накопители» и РАЗРЕШЁННОМ USB устройство показывало «соответствует»
        // (проверено на проде: test3). Теперь такая конфигурация сразу видна как нарушение.
        if (Boolean.TRUE.equals(policy.getForbidUsbStorage()) && !Boolean.TRUE.equals(state.usbStorageBlocked())) {
            violations.add(VIOLATION_USB_STORAGE_ENABLED);
        }

        // --- Заряд батареи ниже минимума (данных нет → не виним) ---
        if (policy.getMinBatteryLevel() != null
                && state.batteryLevel() != null
                && state.batteryLevel() < policy.getMinBatteryLevel()) {
            violations.add(VIOLATION_LOW_BATTERY);
        }

        // --- Давно не выходило на связь ---
        if (policy.getMaxStaleHours() != null && policy.getMaxStaleHours() > 0) {
            if (state.lastSeen() == null) {
                violations.add(VIOLATION_STALE);
            } else if (Duration.between(state.lastSeen(), now).toHours() > policy.getMaxStaleHours()) {
                violations.add(VIOLATION_STALE);
            }
        }

        // --- Шифрование хранилища (G9) ---
        // Политика требует шифрование, а отчёта ещё не было → оценить нельзя (UNKNOWN).
        if (Boolean.TRUE.equals(policy.getRequireEncryption())) {
            if (!state.hasSecurityReport()) {
                return new ComplianceResult(STATUS_UNKNOWN, List.of(), now);
            }
            if (!"ENCRYPTED".equalsIgnoreCase(state.encryptionStatus())) {
                violations.add(VIOLATION_ENCRYPTION_DISABLED);
            }
        }

        // --- Always-on VPN (G9) ---
        if (Boolean.TRUE.equals(policy.getRequireVpn())) {
            if (!state.hasSecurityReport()) {
                return new ComplianceResult(STATUS_UNKNOWN, List.of(), now);
            }
            if (!Boolean.TRUE.equals(state.vpnActive())) {
                violations.add(VIOLATION_VPN_NOT_ACTIVE);
            }
        }

        // --- CA-сертификаты установлены (G9) ---
        // Требование действует, если к конфигурации привязан хотя бы один сертификат.
        if (state.requiredCaCount() != null && state.requiredCaCount() > 0) {
            if (!state.hasSecurityReport()) {
                return new ComplianceResult(STATUS_UNKNOWN, List.of(), now);
            }
            int installed = state.installedCaCount() == null ? 0 : state.installedCaCount();
            if (installed < state.requiredCaCount()) {
                violations.add(VIOLATION_CERT_MISSING);
            }
        }

        // --- Bluetooth allowlist: сопряжено устройство вне списка (V43) ---
        // Требование действует, если администратор включил режим allowlist для конфигурации.
        // Нет отчёта устройства о безопасности → оценить нельзя (UNKNOWN), а не ложное нарушение.
        // Пустой allowlist при включённом режиме = строгий режим: «ничего сопрягать нельзя».
        if (Boolean.TRUE.equals(state.bluetoothAllowlistEnforced())) {
            if (!state.hasSecurityReport()) {
                return new ComplianceResult(STATUS_UNKNOWN, List.of(), now);
            }
            Set<String> allowed = new LinkedHashSet<>();
            if (state.allowedBluetoothDevices() != null) {
                for (String m : state.allowedBluetoothDevices()) {
                    if (m != null && !m.trim().isEmpty()) {
                        allowed.add(m.trim().toUpperCase(Locale.ROOT));
                    }
                }
            }
            List<String> bonded = state.bondedBluetoothDevices() == null
                    ? List.of() : state.bondedBluetoothDevices();
            for (String mac : bonded) {
                String v = mac == null ? "" : mac.trim().toUpperCase(Locale.ROOT);
                if (!v.isEmpty() && !allowed.contains(v)) {
                    violations.add(VIOLATION_BLUETOOTH_UNEXPECTED_DEVICE);
                    break; // достаточно одного факта для нарушения
                }
            }
        }

        // --- Accessibility-мониторинг активен (P3, V50) ---
        // Требование выведено из «запрета приложений вне списка» (blockUnlistedApps): этот режим
        // (контроль foreground-приложения и «снимок экрана») без accessibility-сервиса MDM
        // не работает — политика есть, а контроля нет (слепая зона, уже ловилась на стенде).
        // null из отчёта (APK без поля) — «данных нет» ≠ «выключено», нарушение не фиксируем.
        if (Boolean.TRUE.equals(policy.getRequireMonitoring())
                && Boolean.FALSE.equals(state.accessibilityEnabled())) {
            violations.add(VIOLATION_MONITORING_INACTIVE);
        }

        // --- Root / незащищённая сборка ОС ---
        // Нарушение без выключателя в политике: root — факт компрометации (любая политика
        // безопасности на рутованном устройстве обходится). null (старый APK без поля) —
        // это «данных нет», нарушение не фиксируем, чтобы не винить устройство молча.
        if (Boolean.TRUE.equals(state.rooted())) {
            violations.add(VIOLATION_DEVICE_ROOTED);
        }

        String status = violations.isEmpty() ? STATUS_OK : STATUS_VIOLATION;
        return new ComplianceResult(status, violations, now);
    }

    /** Преобразует {@link OffsetDateTime} в {@link LocalDateTime} UTC (для {@code lastSeen}). */
    public static LocalDateTime toLocalUtc(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }
}

