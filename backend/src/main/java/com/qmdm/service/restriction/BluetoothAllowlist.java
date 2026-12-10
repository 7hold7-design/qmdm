package com.qmdm.service.restriction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Bluetooth allowlist: нормализация списка разрешённых Bluetooth-устройств.
 *
 * <p><b>Зачем отдельный класс.</b> Публичного per-device whitelist Bluetooth в Android нет,
 * поэтому политика двухслойная (предсопряжение + запрет конфигурирования). Список приходит
 * от администратора <b>недоверенным</b> вводом ({@code 04-security-mdm.md} §2) и уходит на
 * устройство; {@code createBond()} вызывается по этим MAC. Значит формат обязан быть строгим:
 * иначе сопряжение молча не сработает, а администратор не узнает причину.
 *
 * <p>Класс <b>чистый</b> (без Spring/Android) — проверяется JVM-тестом
 * ({@code BluetoothAllowlistTest}); зеркало клиентской части {@code launcher/util/BluetoothPolicy}.
 *
 * <p><b>Формат строки:</b> одна запись на строку {@code <метка>|<MAC>}; метка необязательна
 * (тогда строка — только MAC). MAC канонизируется в верхний регистр, дедупликация — по MAC.
 */
public final class BluetoothAllowlist {

    /** Защитный предел числа записей (не даёт «залить» поле конфигурации). */
    public static final int MAX_ENTRIES = 128;

    /** Максимальная длина метки устройства (обрезка). */
    private static final int MAX_LABEL = 64;

    /** Формат MAC: шесть октетов {@code XX:XX:XX:XX:XX:XX} в hex. */
    private static final Pattern MAC_PATTERN =
            Pattern.compile("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$");

    private BluetoothAllowlist() {
    }

    /** Запись allowlist: метка (может быть пустой) и канонический MAC. */
    public static final class Device {
        private final String label;
        private final String mac;

        Device(String label, String mac) {
            this.label = label;
            this.mac = mac;
        }

        public String getLabel() {
            return label;
        }

        public String getMac() {
            return mac;
        }
    }

    /** Совпадает ли строка с форматом MAC. */
    public static boolean isValidMac(String mac) {
        return mac != null && MAC_PATTERN.matcher(mac.trim()).matches();
    }

    /**
     * Разбор строки allowlist в список устройств (для отображения/диагностики).
     * Невалидные строки пропускаются; MAC приводится к верхнему регистру.
     */
    public static List<Device> parse(String raw) {
        List<Device> result = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return result;
        }
        for (String line : raw.split("\r?\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String label = "";
            String mac = trimmed;
            int bar = trimmed.indexOf('|');
            if (bar >= 0) {
                label = trimmed.substring(0, bar).trim();
                mac = trimmed.substring(bar + 1).trim();
            }
            if (!isValidMac(mac)) {
                continue;
            }
            result.add(new Device(sanitizeLabel(label), mac.toUpperCase(Locale.ROOT)));
            if (result.size() >= MAX_ENTRIES) {
                break;
            }
        }
        return result;
    }

    /** Список канонических MAC (верхний регистр) из строки allowlist — для compliance. */
    public static List<String> macs(String raw) {
        List<String> result = new ArrayList<>();
        for (Device d : parse(raw)) {
            result.add(d.getMac());
        }
        return result;
    }

    /**
     * Нормализует недоверенный ввод в каноническую строку (или {@code null}, если после
     * нормализации ничего не осталось). Обрезка, отсев невалидных MAC, дедупликация по MAC
     * (порядок первого появления), ограничение {@link #MAX_ENTRIES}.
     */
    public static String normalize(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        // mac -> label (дедупликация по MAC, сохраняем первую метку).
        Map<String, String> byMac = new LinkedHashMap<>();
        for (String line : raw.split("\r?\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String label = "";
            String mac = trimmed;
            int bar = trimmed.indexOf('|');
            if (bar >= 0) {
                label = trimmed.substring(0, bar).trim();
                mac = trimmed.substring(bar + 1).trim();
            }
            if (!isValidMac(mac)) {
                continue;
            }
            String key = mac.toUpperCase(Locale.ROOT);
            byMac.putIfAbsent(key, sanitizeLabel(label));
            if (byMac.size() >= MAX_ENTRIES) {
                break;
            }
        }
        if (byMac.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : byMac.entrySet()) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(e.getValue()).append('|').append(e.getKey());
        }
        return sb.toString();
    }

    /** Число строк с невалидным форматом MAC (диагностический лог — без самих значений). */
    public static int rejectedCount(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return 0;
        }
        int rejected = 0;
        for (String line : raw.split("\r?\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String mac = trimmed;
            int bar = trimmed.indexOf('|');
            if (bar >= 0) {
                mac = trimmed.substring(bar + 1).trim();
            }
            if (!isValidMac(mac)) {
                rejected++;
            }
        }
        return rejected;
    }

    /** Метка без разделителя и управляющих символов; обрезка по {@link #MAX_LABEL}. */
    private static String sanitizeLabel(String label) {
        if (label == null) {
            return "";
        }
        String cleaned = label.replace("|", " ").replaceAll("[\\p{Cntrl}]", " ").trim();
        if (cleaned.length() > MAX_LABEL) {
            cleaned = cleaned.substring(0, MAX_LABEL).trim();
        }
        return cleaned;
    }
}

