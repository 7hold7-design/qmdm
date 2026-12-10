package com.qmdm.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Логика split-пакетов приложений (APKS / XAPK / APKM) — чистые функции.
 *
 * <p><b>Зачем это нужно.</b> Современные приложения распространяются не одиночным APK,
 * а <b>ZIP-контейнером</b> из base-APK и split-ов:
 * <ul>
 *   <li><b>APKS</b> (bundletool/AAB) — {@code base-master.apk} + {@code base-<config>.apk}, {@code toc.pb};</li>
 *   <li><b>XAPK</b> (APKPure) — {@code <pkg>.apk} + {@code config.<abi>.apk} + {@code manifest.json};</li>
 *   <li><b>APKM</b> (APKMirror) — {@code meta.sai_v2.json} (id-ы split-ов) + {@code info.json}.</li>
 * </ul>
 *
 * <p>Имена внутри контейнера — <b>недоверенный ввод</b> (файл загружает пользователь панели):
 * отсюда обязательные {@link #isSafeEntryName(String)} (защита от Zip Slip) и лимиты
 * {@link #MAX_ENTRIES}/{@link #MAX_TOTAL_UNCOMPRESSED_BYTES} (защита от ZIP-бомбы).
 * Соответствие правилам — {@code .clinerules/04-security-mdm.md} §2.
 *
 * <p>Класс не зависит от Spring и от Android: тот же разбор манифеста и выбор base
 * применяется на сервере (метаданные для панели) и на клиенте (установка по split-id).
 */
public final class SplitApkBundle {

    /** Расширения контейнеров (в нижнем регистре). */
    public static final Set<String> BUNDLE_EXTENSIONS = Set.of("apks", "xapk", "apkm");

    /** Максимум записей в контейнере (ZIP-бомба). */
    public static final int MAX_ENTRIES = 5_000;

    /** Максимум суммарного <b>распакованного</b> размера APK-частей (ZIP-бомба). */
    public static final long MAX_TOTAL_UNCOMPRESSED_BYTES = 4L * 1024 * 1024 * 1024;

    /** Максимум, который читаем из файла-манифеста контейнера. */
    public static final int MAX_MANIFEST_BYTES = 1 << 20;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SplitApkBundle() {
    }

    // ------------------------------------------------------------------ формат

    /**
     * Является ли имя файла контейнером по расширению ({@code .apks}/{@code .xapk}/{@code .apkm}).
     * Query/fragment отбрасываются — имя может прийти из URL.
     */
    public static boolean isBundleName(String fileName) {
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

    /** ZIP-магия: {@code PK\x03\x04} (обычный), {@code PK\x05\x06} (пустой), {@code PK\x07\x08} (spanned). */
    public static boolean isZipMagic(byte[] header) {
        if (header == null || header.length < 4) {
            return false;
        }
        return header[0] == 0x50 && header[1] == 0x4B
                && (header[2] == 0x03 || header[2] == 0x05 || header[2] == 0x07)
                && (header[3] == 0x04 || header[3] == 0x06 || header[3] == 0x08);
    }

    // ------------------------------------------------------------------ манифест

    /**
     * Сведения из файла-манифеста контейнера.
     *
     * @param packageName   имя пакета (если указано в манифесте)
     * @param versionName   версия (строка)
     * @param versionCode   код версии
     * @param splitIdByFile нормализованное имя файла → split-id ({@code base}, {@code config.arm64_v8a}, …)
     */
    public record BundleManifest(String packageName, String versionName, Integer versionCode,
                                 Map<String, String> splitIdByFile) {
        public boolean isEmpty() {
            return packageName == null && versionName == null && versionCode == null && splitIdByFile.isEmpty();
        }
    }

    /**
     * Разбирает {@code manifest.json} (XAPK) / {@code meta.sai_v2.json} (SAI v2) / {@code info.json} (APKM).
     * Поля читаются «мягко»: у форматов разные имена ({@code package_name} / {@code apk_package_name}).
     * Ошибка разбора не бросается — возвращается пустой манифест (метаданные не критичны).
     */
    public static BundleManifest parseManifest(String json) {
        Map<String, String> splitIds = new HashMap<>();
        String pkg = null;
        String versionName = null;
        Integer versionCode = null;
        if (json == null || json.isBlank()) {
            return new BundleManifest(null, null, null, splitIds);
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            pkg = text(root, "package_name", "apk_package_name", "packageName");
            versionName = text(root, "version_name", "versionName");
            versionCode = intOrNull(root, "version_code", "versionCode");
            JsonNode splits = root.get("split_apks");
            if (splits != null && splits.isArray()) {
                for (JsonNode split : splits) {
                    String file = text(split, "file");
                    if (file == null || file.isBlank()) {
                        continue;
                    }
                    String id = text(split, "id");
                    splitIds.put(normalizeEntry(file), id == null ? "" : id);
                }
            }
        } catch (Exception e) {
            // Манифест — вспомогательный источник; при сбое работаем на эвристиках.
        }
        return new BundleManifest(blankToNull(pkg), blankToNull(versionName), versionCode, splitIds);
    }

    /** Base-запись по манифестам контейнера (split-id == {@code base}). */
    public static Optional<String> baseFromManifests(List<String> apkEntries, List<String> manifestJsonTexts) {
        if (apkEntries == null || apkEntries.isEmpty() || manifestJsonTexts == null) {
            return Optional.empty();
        }
        for (String json : manifestJsonTexts) {
            for (Map.Entry<String, String> entry : parseManifest(json).splitIdByFile().entrySet()) {
                if ("base".equalsIgnoreCase(entry.getValue())) {
                    String matched = matchEntry(apkEntries, entry.getKey());
                    if (matched != null) {
                        return Optional.of(matched);
                    }
                }
            }
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------------ base / split

    /**
     * Является ли запись split-ом (а не base) — по имени, когда манифеста нет.
     * Base: {@code base.apk} / {@code base-master.apk} (bundletool) / произвольное имя
     * (например {@code com.foo.bar.apk} в XAPK).
     */
    public static boolean isSplitEntryName(String entryName) {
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
        return lower.startsWith("base-")      // base-arm64_v8a.apk (split пакета base)
                || lower.startsWith("split")  // split_config.xxhdpi.apk
                || lower.startsWith("config") // config.arm64_v8a.apk
                || lower.contains(".config.")
                || lower.startsWith("assetpack");
    }

    /**
     * Выбирает base-APK контейнера.
     *
     * <p>Порядок: манифест ({@code id == "base"}) → единственная не-split запись →
     * имена {@code base.apk}/{@code base-master.apk} → самая крупная запись.
     *
     * @param apkEntries        имена APK-записей внутри контейнера
     * @param sizesByEntry      распакованные размеры (может быть {@code null})
     * @param manifestJsonTexts тексты манифестов контейнера (может быть {@code null})
     * @return имя base-записи или {@code null}, если контейнер пуст
     */
    public static String pickBaseEntry(List<String> apkEntries, Map<String, Long> sizesByEntry,
                                       List<String> manifestJsonTexts) {
        if (apkEntries == null || apkEntries.isEmpty()) {
            return null;
        }
        Optional<String> fromManifest = baseFromManifests(apkEntries, manifestJsonTexts);
        if (fromManifest.isPresent()) {
            return fromManifest.get();
        }
        List<String> candidates = new ArrayList<>();
        for (String entry : apkEntries) {
            if (!isSplitEntryName(entry)) {
                candidates.add(entry);
            }
        }
        if (candidates.isEmpty()) {
            candidates = new ArrayList<>(apkEntries);
        }
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        for (String preferred : new String[]{"base.apk", "base-master.apk"}) {
            for (String candidate : candidates) {
                if (basename(candidate).equalsIgnoreCase(preferred)) {
                    return candidate;
                }
            }
        }
        String best = candidates.get(0);
        long bestSize = -1;
        for (String candidate : candidates) {
            long size = sizesByEntry == null ? 0L : sizesByEntry.getOrDefault(candidate, 0L);
            if (size > bestSize) {
                bestSize = size;
                best = candidate;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ безопасность

    /**
     * Безопасно ли имя записи архива (защита от Zip Slip).
     * Отклоняются: пустое, абсолютное, с {@code ..}/{@code .}, с обратным слэшем, с управляющими символами.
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
            return false; // C:/…
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                return false;
            }
        }
        for (String segment : name.split("/")) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ архитип

    /**
     * Best-effort архитип по именам split-ов ({@code config.arm64_v8a} → {@code arm64}).
     * Несколько архитектур в одном контейнере → {@code universal}; нет данных → {@code null}.
     */
    public static String guessArchType(List<String> apkEntries) {
        if (apkEntries == null) {
            return null;
        }
        java.util.Set<String> found = new java.util.LinkedHashSet<>();
        for (String entry : apkEntries) {
            String name = basename(entry).toLowerCase(Locale.ROOT);
            if (name.contains("arm64")) {
                found.add("arm64");
            } else if (name.contains("armeabi") || name.contains("armv7") || name.contains("arm32")) {
                found.add("armeabi");
            } else if (name.contains("x86_64")) {
                found.add("x86_64");
            } else if (name.contains("x86")) {
                found.add("x86");
            }
        }
        if (found.isEmpty()) {
            return null;
        }
        return found.size() == 1 ? found.iterator().next() : "universal";
    }

    // ------------------------------------------------------------------ helpers

    /** Имя записи без каталогов. */
    public static String basename(String entryName) {
        if (entryName == null) {
            return "";
        }
        String normalized = entryName.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        return slash >= 0 ? normalized.substring(slash + 1) : normalized;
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

    private static String text(JsonNode node, String... keys) {
        if (node == null) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = node.get(key);
            if (value != null && !value.isNull()) {
                return value.asText();
            }
        }
        return null;
    }

    private static Integer intOrNull(JsonNode node, String... keys) {
        if (node == null) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = node.get(key);
            if (value == null || value.isNull()) {
                continue;
            }
            if (value.isNumber()) {
                return value.asInt();
            }
            try {
                return Integer.parseInt(value.asText().trim());
            } catch (NumberFormatException ignored) {
                // значение не число — пробуем следующий ключ
            }
        }
        return null;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
