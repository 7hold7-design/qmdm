package com.qmdm.service;

import com.qmdm.util.SplitApkBundle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.dongliu.apk.parser.ApkFile;
import net.dongliu.apk.parser.bean.ApkMeta;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Определение метаданных загруженного приложения — одиночного APK <b>или</b>
 * контейнера {@code .apks/.xapk/.apkm}.
 *
 * <p><b>Почему один сервис на оба случая.</b> Контейнер — это тоже ZIP, поэтому «определить
 * по ZIP-магии» нельзя: одиночный APK — ZIP с {@code AndroidManifest.xml} в корне, а контейнер —
 * ZIP, внутри которого лежат APK. Единственный надёжный признак — <b>попытка разобрать файл
 * как APK</b>: получилось → APK; не получилось → контейнер, и метаданные берём из base-APK.
 * Так работает и файл с переименованным расширением.
 *
 * <p>Недоверенный ввод: лимиты числа записей, суммарного распакованного размера и размера
 * манифеста ({@link SplitApkBundle}), имена записей проверяются {@link SplitApkBundle#isSafeEntryName};
 * временный файл всегда удаляется ({@code .clinerules/04-security-mdm.md} §2).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ApkInspectionService {

    /** Имена файлов-манифестов внутри контейнеров (XAPK / SAI v2 для APKM / APKM info). */
    private static final List<String> BUNDLE_MANIFEST_NAMES =
            List.of("manifest.json", "meta.sai_v2.json", "info.json");

    private final ApkSignatureService apkSignatureService;

    /**
     * Метаданные приложения.
     *
     * @param bundle     {@code true} — файл был контейнером split-пакета
     * @param splitCount число APK-частей в контейнере (для одиночного APK — {@code 1})
     * @param archType   best-effort архитип из имён split-ов ({@code arm64}/{@code universal}/…)
     */
    public record ApkMetadata(String packageName, String appName, String versionName, Integer versionCode,
                              String signatureChecksum, boolean bundle, int splitCount, String archType) {
    }

    /** Определяет метаданные файла (не бросает исключений — при сбое возвращает пустые значения). */
    public ApkMetadata inspect(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            return empty(false);
        }
        // 1) Одиночный APK: apk-parser читает AndroidManifest.xml из корня архива.
        try (ApkFile apkFile = new ApkFile(file.toFile())) {
            ApkMeta meta = apkFile.getApkMeta();
            if (meta != null && meta.getPackageName() != null) {
                return new ApkMetadata(meta.getPackageName(), meta.getName(), meta.getVersionName(),
                        meta.getVersionCode() != null ? meta.getVersionCode().intValue() : null,
                        apkSignatureService.computeSignatureChecksum(file.toFile()), false, 1, null);
            }
        } catch (Exception e) {
            log.debug("Not a single APK ({}): {}", file.getFileName(), e.getMessage());
        }
        // 2) Контейнер APKS/XAPK/APKM: метаданные base-APK.
        return inspectBundle(file);
    }

    private static ApkMetadata empty(boolean bundle) {
        return new ApkMetadata(null, null, null, null, null, bundle, 0, null);
    }

    private ApkMetadata inspectBundle(Path file) {
        List<String> apkEntries = new ArrayList<>();
        Map<String, Long> sizes = new LinkedHashMap<>();
        List<String> manifests = new ArrayList<>();
        try (ZipFile zip = new ZipFile(file.toFile())) {
            if (!collectEntries(zip, apkEntries, sizes, manifests)) {
                return empty(true);
            }
            if (apkEntries.isEmpty()) {
                log.warn("Bundle {} contains no APK entries", file.getFileName());
                return empty(true);
            }
            String baseEntry = SplitApkBundle.pickBaseEntry(apkEntries, sizes, manifests);
            ZipEntry base = baseEntry == null ? null : zip.getEntry(baseEntry);
            if (base == null) {
                log.warn("Bundle {}: base APK not resolved", file.getFileName());
                return empty(true);
            }
            Path temp = Files.createTempFile("qmdm-bundle-", ".apk");
            try {
                try (InputStream in = zip.getInputStream(base)) {
                    Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
                }
                String pkg = null;
                String appName = null;
                String versionName = null;
                Integer versionCode = null;
                try (ApkFile apkFile = new ApkFile(temp.toFile())) {
                    ApkMeta meta = apkFile.getApkMeta();
                    if (meta != null) {
                        pkg = meta.getPackageName();
                        appName = meta.getName();
                        versionName = meta.getVersionName();
                        versionCode = meta.getVersionCode() != null ? meta.getVersionCode().intValue() : null;
                    }
                }
                String signature = apkSignatureService.computeSignatureChecksum(temp.toFile());
                log.info("Bundle inspected: parts={}, base={}, pkg={}, version={}",
                        apkEntries.size(), SplitApkBundle.basename(baseEntry), pkg, versionName);
                return new ApkMetadata(pkg, appName, versionName, versionCode, signature,
                        true, apkEntries.size(), SplitApkBundle.guessArchType(apkEntries));
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (Exception e) {
            log.warn("Bundle inspection failed for {}: {}", file.getFileName(), e.getMessage());
            return empty(true);
        }
    }

    private boolean collectEntries(ZipFile zip, List<String> apkEntries, Map<String, Long> sizes,
                                   List<String> manifests) {
        long totalUncompressed = 0;
        int count = 0;
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (++count > SplitApkBundle.MAX_ENTRIES) {
                log.warn("Bundle has more than {} entries — rejected", SplitApkBundle.MAX_ENTRIES);
                return false;
            }
            String name = entry.getName();
            if (!SplitApkBundle.isSafeEntryName(name)) {
                log.warn("Skipping unsafe bundle entry: {}", name);
                continue;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".apk")) {
                long size = Math.max(entry.getSize(), 0L);
                totalUncompressed += size;
                if (totalUncompressed > SplitApkBundle.MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    log.warn("Bundle uncompressed size exceeds {} bytes — rejected",
                            SplitApkBundle.MAX_TOTAL_UNCOMPRESSED_BYTES);
                    return false;
                }
                apkEntries.add(name);
                sizes.put(name, size);
            } else {
                for (String manifestName : BUNDLE_MANIFEST_NAMES) {
                    if (lower.equals(manifestName) || lower.endsWith("/" + manifestName)) {
                        String text = readText(zip, entry);
                        if (text != null) {
                            manifests.add(text);
                        }
                        break;
                    }
                }
            }
        }
        return true;
    }

    private String readText(ZipFile zip, ZipEntry entry) {
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > SplitApkBundle.MAX_MANIFEST_BYTES) {
                    break;
                }
                out.write(buffer, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }
}
