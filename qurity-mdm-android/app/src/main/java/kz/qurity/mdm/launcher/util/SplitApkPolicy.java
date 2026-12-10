/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
 * Derived from Headwind MDM `XapkUtils.java` (Apache-2.0, Copyright (C) 2019 Headwind
 * Solutions LLC) — см. NOTICE.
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Логика split-пакетов приложений (APKS / XAPK / APKM) — чистые функции без Android.
 *
 * <p>Контейнер — это ZIP: base-APK + 0..N split-ов. Платформа различает их по атрибуту
 * {@code split} в манифесте, но при установке принято писать base под именем {@code base.apk},
 * а split-ы — под их split-именами (так делают SAI и bundletool).
 *
 * <p>Имена внутри архива — недоверенный ввод: {@link #isSafeEntryName(String)} закрывает
 * Zip Slip (запись за пределы каталога распаковки), а {@link #MAX_ENTRIES} /
 * {@link #MAX_TOTAL_UNCOMPRESSED_BYTES} — ZIP-бомбу (см. {@code 04-security-mdm.md} §2).
 *
 * <p>Сервер применяет ту же логику ({@code com.qmdm.util.SplitApkBundle}) для метаданных панели,
 * поэтому выбор base-APK на клиенте и на сервере совпадает.
 */
public final class SplitApkPolicy {

    /** Расширения контейнеров. */
    public static final Set<String> BUNDLE_EXTENSIONS =
            java.util.Collections.unmodifiableSet(new HashSet<>(Arrays.asList("apks", "xapk", "apkm")));

    /** Имя base-части в сессии PackageInstaller. */
    public static final String BASE_FILE_NAME = "base.apk";

    /** Максимум записей в контейнере (ZIP-бомба). */
    public static final int MAX_ENTRIES = 5000;

    /** Максимум суммарного распакованного размера APK-частей (ZIP-бомба). */
    public static final long MAX_TOTAL_UNCOMPRESSED_BYTES = 4L * 1024 * 1024 * 1024;

    /** Максимум, который читаем из файла-манифеста контейнера. */
    public static final int MAX_MANIFEST_BYTES = 1 << 20;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SplitApkPolicy() {
    }

    /** Контейнер ли это по расширению ({@code .apks}/{@code .xapk}/{@code .apkm}). */
    public static boolean isBundleFileName(String fileName) {
        if (fileName == null) {
            return false;
        }
        String name = fileName;
        int q = name.indexOf('?');
        if (q >= 0) {
            name = name.substring(0, q);
        }
        int h = name.indexOf('#');
        if (h >= 0) {
            name = name.substring(0, h);
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return false;
        }
        return BUNDLE_EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    /**
     * Split ли это (а не base) — по имени, когда манифеста нет.
     * base: {@code base.apk} / {@code base-master.apk} (bundletool) / произвольное имя
     * (например {@code com.foo.bar.apk} в XAPK).
     */
    public static boolean isSplitEntry(String entryName) {
        String base = basename(entryName);
        if (base.isEmpty()) {
            return false;
        }
        String lower = base.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".apk")) {
            lower = lower.substring(0, lower.length() - 4);
        }
        if (lower.equals("base") || lower.equals("base-master")) {
            return false;
        }
        return lower.startsWith("base-")
                || lower.startsWith("split")
                || lower.startsWith("config")
                || lower.contains(".config.")
                || lower.startsWith("assetpack");
    }

    /**
     * Безопасно ли имя записи архива (защита от Zip Slip).
     * Отклоняются: пустое, абсолютное, {@code C:/}, с {@code ..}/{@code .}, с управляющими символами.
     */
    public static boolean isSafeEntryName(String entryName) {
        if (entryName == null) {
            return false;
        }
        String name = entryName.replace('\\', '/').trim();
        if (name.isEmpty() || name.length() > 1024 || name.startsWith("/")) {
            return false;
        }
        if (name.length() > 1 && name.charAt(1) == ':' && Character.isLetter(name.charAt(0))) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                return false;
            }
        }
        String[] segments = name.split("/");
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    /** Имя записи без каталогов. */
    public static String basename(String entryName) {
        if (entryName == null) {
            return "";
        }
        String normalized = entryName.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        return slash >= 0 ? normalized.substring(slash + 1) : normalized;
    }

    // ---------------------------------------------------------------- base

    /** Имя base-записи по split-id == {@code base} из манифестов контейнера (или {@code null}). */
    public static String baseFromManifests(List<String> apkEntries, List<String> manifestJsonTexts) {
        if (apkEntries == null || apkEntries.isEmpty() || manifestJsonTexts == null) {
            return null;
        }
        for (String json : manifestJsonTexts) {
            Map<String, String> splitIds = splitIdsFromJson(json);
            for (Map.Entry<String, String> entry : splitIds.entrySet()) {
                if (entry.getValue() != null && "base".equalsIgnoreCase(entry.getValue())) {
                    String matched = matchEntry(apkEntries, entry.getKey());
                    if (matched != null) {
                        return matched;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Выбирает base-APK контейнера.
     * Порядок: манифест → единственная не-split запись → {@code base.apk}/{@code base-master.apk} →
     * самая крупная запись.
     */
    public static String pickBaseEntry(List<String> apkEntries, Map<String, Long> sizesByEntry,
                                       List<String> manifestJsonTexts) {
        if (apkEntries == null || apkEntries.isEmpty()) {
            return null;
        }
        String fromManifest = baseFromManifests(apkEntries, manifestJsonTexts);
        if (fromManifest != null) {
            return fromManifest;
        }
        List<String> candidates = new ArrayList<>();
        for (String entry : apkEntries) {
            if (!isSplitEntry(entry)) {
                candidates.add(entry);
            }
        }
        if (candidates.isEmpty()) {
            candidates = new ArrayList<>(apkEntries);
        }
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        String[] preferred = {"base.apk", "base-master.apk"};
        for (String name : preferred) {
            for (String candidate : candidates) {
                if (basename(candidate).equalsIgnoreCase(name)) {
                    return candidate;
                }
            }
        }
        String best = candidates.get(0);
        long bestSize = -1;
        for (String candidate : candidates) {
            Long size = sizesByEntry == null ? null : sizesByEntry.get(candidate);
            long value = size == null ? 0L : size;
            if (value > bestSize) {
                bestSize = value;
                best = candidate;
            }
        }
        return best;
    }

    /** Имя split-части для сессии (без проверки «split ли это» — решает вызывающий). */
    public static String splitWriteName(String entryName, String splitId) {
        String candidate = sanitizeName(splitId);
        if (candidate.isEmpty()) {
            candidate = sanitizeName(basename(entryName));
        }
        if (candidate.isEmpty()) {
            candidate = "split.apk";
        }
        if (!candidate.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            candidate = candidate + ".apk";
        }
        return candidate;
    }

    /**
     * Имя файла для записи в сессию {@code PackageInstaller}: base → {@code base.apk},
     * split → sanitized split-id (например {@code config.arm64_v8a.apk}).
     */
    public static String sessionWriteName(String entryName, String splitId) {
        return isSplitEntry(entryName) ? splitWriteName(entryName, splitId) : BASE_FILE_NAME;
    }

    /** Оставляет в имени только безопасные символы ({@code [A-Za-z0-9._-]}), ≤ 100 символов. */
    public static String sanitizeName(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length() && sb.length() < 100; i++) {
            char c = value.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-';
            if (ok) {
                sb.append(c);
            }
        }
        String result = sb.toString();
        if (".".equals(result) || "..".equals(result)) {
            return "";
        }
        return result;
    }

    // ---------------------------------------------------------------- helpers

    /** Пары «файл → split-id» из manifest.json / meta.sai_v2.json / info.json. */
    public static Map<String, String> splitIdsFromJson(String json) {
        Map<String, String> result = new HashMap<>();
        if (json == null || json.trim().isEmpty()) {
            return result;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode splits = root == null ? null : root.get("split_apks");
            if (splits != null && splits.isArray()) {
                for (JsonNode split : splits) {
                    JsonNode file = split.get("file");
                    if (file == null || file.isNull()) {
                        continue;
                    }
                    JsonNode id = split.get("id");
                    result.put(normalizeEntry(file.asText()),
                            id == null || id.isNull() ? "" : id.asText());
                }
            }
        } catch (Exception e) {
            // Манифест вспомогателен: при сбое работают эвристики по именам.
        }
        return result;
    }

    private static String matchEntry(List<String> apkEntries, String wantedNormalized) {
        for (String entry : apkEntries) {
            if (normalizeEntry(entry).equals(wantedNormalized)) {
                return entry;
            }
        }
        String wantedBase = basename(wantedNormalized);
        for (String entry : apkEntries) {
            if (basename(entry).toLowerCase(Locale.ROOT).equals(wantedBase)) {
                return entry;
            }
        }
        return null;
    }

    /** Нормализация имени из манифеста (нижний регистр, прямые слэши, без префикса {@code ./}). */
    public static String normalizeEntry(String name) {
        if (name == null) {
            return "";
        }
        String normalized = name.replace('\\', '/').toLowerCase(Locale.ROOT);
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized;
    }
}
