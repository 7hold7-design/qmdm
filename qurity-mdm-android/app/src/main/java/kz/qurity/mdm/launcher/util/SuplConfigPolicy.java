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

import java.util.regex.Pattern;

/**
 * Правило применения SUPL-сервера: A-GPS в закрытой сети без интернета.
 *
 * <p>Хост/порт приходят из панели («Настройки → Геолокация и трек») в конфигурации устройства
 * ({@code ServerConfig.suplEnabled/suplHost/suplPort}) и — при {@code suplEnabled=true} — пишутся в
 * {@code Settings.Global.supl_host/supl_port} (см. {@code helper/SuplConfigApplier}). Значения
 * <b>недоверенные</b> (§2 {@code 04-security-mdm.md}): правило чистое (без Android-API) и
 * отбраковывает мусор до записи системной настройки.
 *
 * <p>Покрыто JVM-тестами {@code SuplConfigPolicyTest}.
 */
public final class SuplConfigPolicy {

    /** Порт SUPL по умолчанию (plain SUPL). */
    public static final int DEFAULT_PORT = 7275;
    public static final int MIN_PORT = 1;
    public static final int MAX_PORT = 65535;

    /** Максимальная длина хоста (RFC 1035 + запас). */
    public static final int MAX_HOST_LENGTH = 253;

    /** IPv4 или hostname: метки из букв/цифр/дефисов, начинаются с буквы/цифры. */
    private static final Pattern HOST_PATTERN =
            Pattern.compile("^[A-Za-z0-9]([A-Za-z0-9\\-]{0,62})?(\\.[A-Za-z0-9]([A-Za-z0-9\\-]{0,62})?)*$");

    private SuplConfigPolicy() {
    }

    /** Нормализация хоста: trim; пустое/{@code null} → {@code null}. */
    public static String normalizeHost(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Валиден ли хост как IPv4/hostname (пустой/слишком длинный/с пробелами — нет). */
    public static boolean isHostValid(String host) {
        if (host == null) {
            return false;
        }
        String value = host.trim();
        if (value.isEmpty() || value.length() > MAX_HOST_LENGTH) {
            return false;
        }
        return HOST_PATTERN.matcher(value).matches();
    }

    /** Валиден ли порт ({@code null} — считается валидным: подставится {@link #DEFAULT_PORT}). */
    public static boolean isPortValid(Integer port) {
        if (port == null) {
            return true;
        }
        return port >= MIN_PORT && port <= MAX_PORT;
    }

    /** Порт для записи: {@code null} → {@link #DEFAULT_PORT}; иначе кламп в [1,65535]. */
    public static int resolvePort(Integer port) {
        if (port == null) {
            return DEFAULT_PORT;
        }
        return Math.min(Math.max(port, MIN_PORT), MAX_PORT);
    }

    /**
     * Нужно ли применять SUPL-настройку. Только при {@code enabled == TRUE} и валидных
     * хост/порт — иначе конфигурация негодная и системную настройку менять нельзя.
     */
    public static boolean shouldApply(Boolean enabled, String host, Integer port) {
        return Boolean.TRUE.equals(enabled) && isHostValid(host) && isPortValid(port);
    }
}
