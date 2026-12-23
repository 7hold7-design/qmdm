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

/**
 * Политика перевода устройства на мобильный канал через управление Wi-Fi — <b>чистая логика</b>.
 *
 * <p><b>Зачем отдельный класс.</b> На Android 10 приложение (даже Device Owner) не может
 * переключить радио Wi-Fi ({@code WifiService: setWifiEnabled not allowed for uid=…}), поэтому
 * клиент гасит <b>настроенные сети</b> ({@code WifiManager.disableNetwork}), чтобы трафик пошёл
 * через точку доступа (APN). Набор отключённых «нами» сетей нужно помнить, чтобы политика была
 * <b>обратимой</b>: когда конфигурация снова разрешит Wi-Fi, сети возвращаются в строй.
 * Решение «какие сети отключать / восстанавливать» вынесено из Android-кода
 * ({@link kz.qurity.mdm.launcher.helper.WifiControlHelper}) и покрыто JVM-тестами (по образцу
 * {@link FileAccessPolicy}, {@link ScreenOnPolicy}).
 */
public final class WifiShutdownPolicy {

    private WifiShutdownPolicy() {
        // утилитный класс
    }

    /**
     * Разбор CSV идентификаторов сетей. Битые токены <b>пропускаются</b> (не выбрасывают
     * исключение): испорченная запись не должна ломать восстановление остальных сетей.
     */
    public static List<Integer> parseIds(String csv) {
        List<Integer> result = new ArrayList<>();
        if (csv == null || csv.trim().isEmpty()) {
            return result;
        }
        Set<Integer> seen = new LinkedHashSet<>();
        for (String token : csv.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                seen.add(Integer.parseInt(trimmed));
            } catch (NumberFormatException ignored) {
                // «мусорный» идентификатор — пропускаем, а не роняем разбор всего списка
            }
        }
        result.addAll(seen);
        return result;
    }

    /** Сериализация идентификаторов сетей в CSV (пустой список → пустая строка). */
    public static String formatIds(Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (Integer id : ids) {
            if (id == null) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(id.intValue());
        }
        return builder.toString();
    }

    /**
     * Идентификаторы настроенных сетей, которые ещё нужно отключить: те, что есть на устройстве,
     * но ещё не в списке отключённых «нами». Порядок сохраняется, дубликаты убираются.
     */
    public static List<Integer> idsToDisable(List<Integer> configuredIds, Collection<Integer> knownIds) {
        List<Integer> result = new ArrayList<>();
        if (configuredIds == null) {
            return result;
        }
        Set<Integer> known = new LinkedHashSet<>();
        if (knownIds != null) {
            known.addAll(knownIds);
        }
        Set<Integer> added = new LinkedHashSet<>();
        for (Integer id : configuredIds) {
            if (id != null && !known.contains(id)) {
                added.add(id);
            }
        }
        result.addAll(added);
        return result;
    }

    // ───────────────────── Микропомощник «Wi-Fi off» (targetSdk 28) ─────────────────────

    /**
     * Максимальный API, на котором платформа <b>запрещает</b> переключение радио нашему
     * приложению ({@code targetSdk 36}). Замер на {@code RF8NA0A7SPB}: Android 10 (API 29)
     * отвергает вызов даже для Device Owner, Android 11 (API 30) — принимает.
     */
    public static final int MAX_RADIO_FORBIDDEN_API = 29;

    /**
     * Контракт вызова микропомощника. Обязан совпадать с его манифестом и
     * {@code WifiOffReceiver} (модуль {@code :wifi-off-helper}): расхождение = вызов,
     * который молча ничего не делает.
     */
    public static final String HELPER_PACKAGE = "kz.qurity.mdm.wifioff";
    /**
     * Компонент-получатель команды. Именно <b>приёмник</b>, а не Service: Android 8+ запрещает
     * фоновый старт сервиса, и вызов из фонового лаунчера падал
     * («Background start not allowed: service Intent … to kz.qurity.mdm.wifioff/.WifiOffService»,
     * дефект найден прогоном на RF8NA0A7SPB 2026-12-23).
     */
    public static final String HELPER_RECEIVER = "kz.qurity.mdm.wifioff.WifiOffReceiver";
    public static final String HELPER_ACTION = "kz.qurity.mdm.wifioff.action.SET_STATE";
    public static final String HELPER_PERMISSION = "kz.qurity.mdm.permission.WIFI_CONTROL";
    public static final String HELPER_EXTRA_STATE = "state";
    public static final String HELPER_EXTRA_CALLBACK = "callback";
    public static final String HELPER_EXTRA_OK = "ok";
    public static final String HELPER_EXTRA_API_LEVEL = "apiLevel";
    public static final String HELPER_EXTRA_ERROR = "error";

    public static final String STATE_ENABLE = "enable";
    public static final String STATE_DISABLE = "disable";

    /** Итог решения «вызывать ли помощника» — чистое значение (Android-вызов выполняется отдельно). */
    public enum HelperDecision {
        /** Установлен, подписан нашим ключом и нужен на этой версии ОС — вызываем. */
        CALL,
        /** Помощник не установлен: работаем резервом «гасить сети» (требование F4). */
        NOT_INSTALLED,
        /** Установлен, но подпись чужая: signature-разрешение вызов не пропустит. */
        SIGNATURE_MISMATCH,
        /** API 30+: радио-вызов разрешён самому приложению (Device Owner) — помощник не нужен. */
        NOT_NEEDED
    }

    /**
     * Решение о вызове микропомощника.
     *
     * @param apiLevel         {@code Build.VERSION.SDK_INT}
     * @param installed        пакет помощника установлен
     * @param signatureMatches подпись помощника совпала с нашей
     */
    public static HelperDecision decideHelper(int apiLevel, boolean installed, boolean signatureMatches) {
        if (apiLevel <= MAX_RADIO_FORBIDDEN_API) {
            if (!installed) {
                return HelperDecision.NOT_INSTALLED;
            }
            return signatureMatches ? HelperDecision.CALL : HelperDecision.SIGNATURE_MISMATCH;
        }
        // Лишний вызов = лишняя поверхность: там, где платформа разрешает вызов нам самим,
        // помощник не используется, даже если он установлен.
        return HelperDecision.NOT_NEEDED;
    }

    /**
     * Совпадает ли хотя бы одна подпись помощника с нашей. Сравнение по множествам и без учёта
     * регистра: после ротации ключа подписей может быть несколько, а отпечатки приходят hex-строкой.
     */
    public static boolean signatureMatches(Collection<String> helperDigests, Collection<String> ownDigests) {
        if (helperDigests == null || ownDigests == null
                || helperDigests.isEmpty() || ownDigests.isEmpty()) {
            return false;
        }
        Set<String> own = new LinkedHashSet<>();
        for (String digest : ownDigests) {
            if (digest != null && !digest.trim().isEmpty()) {
                own.add(digest.trim().toUpperCase(Locale.US));
            }
        }
        for (String digest : helperDigests) {
            if (digest != null && own.contains(digest.trim().toUpperCase(Locale.US))) {
                return true;
            }
        }
        return false;
    }
}
