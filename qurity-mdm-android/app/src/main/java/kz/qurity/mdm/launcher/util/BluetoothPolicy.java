/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Bluetooth allowlist — планирование сопряжения (чистые функции).
 *
 * <p><b>Зачем отдельный класс.</b> Публичного per-device whitelist Bluetooth в Android нет,
 * поэтому политика двухслойная: устройство само сопрягает разрешённые устройства
 * ({@code createBond}) и запрещает изменение настроек Bluetooth
 * ({@code UserManager.DISALLOW_CONFIG_BLUETOOTH}). Здесь считается diff «кого сопрячь» и
 * «кто лишний» — без Android-типов, поэтому логика покрыта JVM-тестом ({@code BluetoothPolicyTest}).
 *
 * <p>Формат строки allowlist — как на сервере ({@code BluetoothAllowlist}): одна запись на
 * строку {@code <метка>|<MAC>}; MAC канонизируется в верхний регистр.
 */
public final class BluetoothPolicy {

    /** Защитный предел числа разрешённых устройств. */
    public static final int MAX_ENTRIES = 128;

    /** Формат MAC (совпадает с серверным). */
    private static final Pattern MAC_PATTERN =
            Pattern.compile("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$");

    private BluetoothPolicy() {
    }

    /** Совпадает ли строка с форматом MAC. */
    public static boolean isValidMac(String mac) {
        return mac != null && MAC_PATTERN.matcher(mac.trim()).matches();
    }

    /** Разрешённые MAC (верхний регистр) из строки allowlist; порядок сохраняется. */
    public static List<String> allowedMacs(String raw) {
        Set<String> seen = new LinkedHashSet<>();
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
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
            if (isValidMac(mac)) {
                seen.add(mac.toUpperCase(Locale.ROOT));
                if (seen.size() >= MAX_ENTRIES) {
                    break;
                }
            }
        }
        return new ArrayList<>(seen);
    }

    /**
     * Что нужно сопрячь: разрешённые MAC, которых ещё нет среди сопряжённых.
     * Идемпотентно — уже сопряжённые не возвращаются.
     */
    public static List<String> toBond(String raw, Collection<String> bonded) {
        Set<String> bondedSet = normalizeUpper(bonded);
        List<String> result = new ArrayList<>();
        for (String mac : allowedMacs(raw)) {
            if (!bondedSet.contains(mac)) {
                result.add(mac);
            }
        }
        return result;
    }

    /**
     * «Лишние» сопряжённые устройства: сопряжены, но отсутствуют в allowlist.
     * Публично снять сопряжение нельзя ({@code removeBond} — скрытый API), поэтому список
     * используется только для честной диагностики/отчёта, а не для удаления.
     */
    public static List<String> extras(String raw, Collection<String> bonded) {
        Set<String> allowed = new LinkedHashSet<>(allowedMacs(raw));
        List<String> result = new ArrayList<>();
        for (String mac : normalizeUpper(bonded)) {
            if (!allowed.contains(mac)) {
                result.add(mac);
            }
        }
        return result;
    }

    private static Set<String> normalizeUpper(Collection<String> values) {
        Set<String> set = new LinkedHashSet<>();
        if (values == null) {
            return set;
        }
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                set.add(v.trim().toUpperCase(Locale.ROOT));
            }
        }
        return set;
    }
}
