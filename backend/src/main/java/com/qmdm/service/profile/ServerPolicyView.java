package com.qmdm.service.profile;

import com.qmdm.model.Configuration;
import com.qmdm.service.restriction.BluetoothAllowlist;
import com.qmdm.service.restriction.RestrictionCatalog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>Эффективные серверные значения</b> устройства: то, что сервер использует для собственных
 * решений (оценка соответствия, сроки хранения) — с учётом профилей.
 *
 * <p><b>Почему «вид», а не сущность.</b> Профиль перекрывает конфигурацию, но записывать
 * переопределение в управляемую JPA-сущность {@link Configuration} нельзя: это изменение политики
 * всего парка и лишний dirty-check/flush на коммите транзакции. Поэтому значения собираются в
 * память: {@code base} (конфигурация) + {@code applied} (перекрытия профилей из
 * {@link EffectiveSettingsResolver}) и читаются типизированными методами.
 *
 * <p><b>Что здесь кроме серверных политик.</b> Поля конфигурации, влияющие на решения сервера:
 * {@code blockUnlistedApps} (требование «мониторинг активен»), {@code restrictions} (фактическая
 * блокировка USB), VPN/шифрование/Bluetooth-allowlist, {@code adminTotpAllowed}. Все читаются из
 * конфигурации, а переопределения приходят из профиля — иначе панель показывала бы одно, а
 * устройство делало другое.
 *
 * <p>Класс чистый (без Spring и БД) — проверяется {@code ServerPolicyViewTest}.
 */
public record ServerPolicyView(String configurationId, Map<String, String> values) {

    /** Ключи, которые читает сервер (серверные политики + влияющие на решения поля конфигурации). */
    public static final List<String> SERVER_KEYS = List.of(
            "logRetentionDays", "detailedInfoRetentionDays",
            "complianceEnabled", "complianceMinApiLevel", "complianceRequireGps",
            "complianceRequireWifi", "complianceForbidBluetooth", "complianceForbidUsbStorage",
            "complianceMinBatteryLevel", "complianceMaxStaleHours",
            "blockUnlistedApps", "restrictions", "requireEncryption", "vpnEnabled", "vpnAlwaysOn",
            "bluetoothEnforceAllowlist", "bluetoothAllowedDevices", "adminTotpAllowed");

    /** Значения из конфигурации (без профилей). Пустая карта — если конфигурации нет. */
    public static Map<String, String> base(Configuration config) {
        Map<String, String> values = new LinkedHashMap<>();
        if (config == null) {
            return values;
        }
        for (String key : SERVER_KEYS) {
            String value = PolicyFieldRegistry.find(key).isPresent()
                    ? PolicyFieldRegistry.read(config, key)
                    : fromConfiguration(config, key);
            if (value != null && !value.isBlank()) {
                values.put(key, value);
            }
        }
        return values;
    }

    /**
     * Наложение перекрытий профилей на базовые значения.
     *
     * @param applied значения из {@code EffectiveSettingsResolver.Result.applied()};
     *                ключи вне {@link #SERVER_KEYS} игнорируются
     */
    public static ServerPolicyView merge(String configurationId, Map<String, String> base,
                                         Map<String, String> applied) {
        Map<String, String> values = new LinkedHashMap<>(base == null ? Map.of() : base);
        if (applied != null) {
            for (String key : SERVER_KEYS) {
                String value = applied.get(key);
                if (value != null && !value.isBlank()) {
                    values.put(key, value);
                }
            }
        }
        return new ServerPolicyView(configurationId, values);
    }

    /** Пустой вид (нет конфигурации и профилей) — безопасные дефолты. */
    public static ServerPolicyView empty() {
        return new ServerPolicyView(null, Map.of());
    }

    /** Значение поля ({@code null} — не задано). */
    public String value(String key) {
        return values.get(key);
    }

    // ==================== Типизированные чтения (используются потребителями) ====================

    public Integer logRetentionDays() {
        return integer("logRetentionDays");
    }

    public Integer detailedInfoRetentionDays() {
        return integer("detailedInfoRetentionDays");
    }

    public boolean complianceEnabled() {
        return flag("complianceEnabled");
    }

    public Integer complianceMinApiLevel() {
        return integer("complianceMinApiLevel");
    }

    public boolean complianceRequireGps() {
        return flag("complianceRequireGps");
    }

    public boolean complianceRequireWifi() {
        return flag("complianceRequireWifi");
    }

    public boolean complianceForbidBluetooth() {
        return flag("complianceForbidBluetooth");
    }

    public boolean complianceForbidUsbStorage() {
        return flag("complianceForbidUsbStorage");
    }

    public Integer complianceMinBatteryLevel() {
        return integer("complianceMinBatteryLevel");
    }

    public Integer complianceMaxStaleHours() {
        return integer("complianceMaxStaleHours");
    }

    /** «Запрет приложений вне списка» — из него выводится требование «мониторинг активен». */
    public boolean blockUnlistedApps() {
        return flag("blockUnlistedApps");
    }

    /**
     * Фактическая блокировка USB — <b>производное</b> значение от {@code restrictions}
     * ({@code no_usb_file_transfer} / {@code no_physical_media}), как в {@code ConfigurationService}.
     */
    public boolean usbStorageBlocked() {
        return RestrictionCatalog.blocksUsbStorage(values.get("restrictions"));
    }

    public boolean requireEncryption() {
        return flag("requireEncryption");
    }

    /** VPN-требование действует, только если включён always-on VPN. */
    public boolean requireVpn() {
        return flag("vpnEnabled") && flag("vpnAlwaysOn");
    }

    /** {@code null} — режим allowlist не задан (нарушение не оценивается). */
    public Boolean bluetoothEnforceAllowlist() {
        String raw = values.get("bluetoothEnforceAllowlist");
        return raw == null ? null : Boolean.parseBoolean(raw);
    }

    /** MAC-адреса из allowlist (пустой список — «разрешено ничего»). */
    public List<String> allowedBluetoothDevices() {
        return BluetoothAllowlist.macs(values.get("bluetoothAllowedDevices"));
    }

    /**
     * Второй фактор админ-доступа разрешён? Отсутствие значения — «не мешать» ({@code true}):
     * {@code adminTotpAllowed=false} — единственный способ снять фактор из панели
     * (§4.3 {@code 03-api-contracts.md}).
     */
    public boolean adminTotpAllowed() {
        String raw = values.get("adminTotpAllowed");
        return raw == null || Boolean.parseBoolean(raw);
    }

    // ==================== Helpers ====================

    private boolean flag(String key) {
        return Boolean.parseBoolean(values.getOrDefault(key, "false"));
    }

    private Integer integer(String key) {
        String raw = values.get(key);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;   // битое значение не ломает оценку: «не задано»
        }
    }

    /** Поля конфигурации, которые читает сервер и которые {@code PolicyFieldRegistry} не описывает. */
    private static String fromConfiguration(Configuration c, String key) {
        return switch (key) {
            case "blockUnlistedApps" -> stringify(c.getBlockUnlistedApps());
            case "restrictions" -> c.getRestrictions();
            case "requireEncryption" -> stringify(c.getRequireEncryption());
            case "vpnEnabled" -> stringify(c.getVpnEnabled());
            case "vpnAlwaysOn" -> stringify(c.getVpnAlwaysOn());
            case "bluetoothEnforceAllowlist" -> stringify(c.getBluetoothEnforceAllowlist());
            case "bluetoothAllowedDevices" -> c.getBluetoothAllowedDevices();
            case "adminTotpAllowed" -> stringify(c.getAdminTotpAllowed());
            default -> null;
        };
    }

    private static String stringify(Boolean value) {
        return value == null ? null : value.toString();
    }
}
