package com.qmdm.service;

import com.qmdm.util.SplitApkBundle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.dongliu.apk.parser.ApkFile;
import net.dongliu.apk.parser.bean.ApkMeta;
import net.dongliu.apk.parser.bean.Icon;
import net.dongliu.apk.parser.bean.IconFace;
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
     * Максимальный размер извлекаемой иконки (недоверенный APK — {@code 04-security-mdm.md} §2).
     * Иконки приложений обычно 5–40 КБ; лимит защищает от подсунутого «гигантского» ресурса.
     */
    private static final int MAX_ICON_BYTES = 256 * 1024;

    /**
     * Метаданные приложения.
     *
     * @param bundle     {@code true} — файл был контейнером split-пакета
     * @param splitCount число APK-частей в контейнере (для одиночного APK — {@code 1})
     * @param archType   best-effort архитип из имён split-ов ({@code arm64}/{@code universal}/…)
     * @param iconBytes  байты launcher-иконки (PNG/JPEG/WebP) либо {@code null}, если не извлечь
     * @param iconExt    расширение файла иконки без точки ({@code png}/{@code jpg}/{@code webp}) либо {@code null}
     */
    public record ApkMetadata(String packageName, String appName, String versionName, Integer versionCode,
                              String signatureChecksum, boolean bundle, int splitCount, String archType,
                              byte[] iconBytes, String iconExt) {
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
                ExtractedIcon icon = readIcon(apkFile);
                return new ApkMetadata(meta.getPackageName(), meta.getName(), meta.getVersionName(),
                        meta.getVersionCode() != null ? meta.getVersionCode().intValue() : null,
                        apkSignatureService.computeSignatureChecksum(file.toFile()), false, 1, null,
                        icon == null ? null : icon.bytes(), icon == null ? null : icon.ext());
            }
        } catch (Exception e) {
            log.debug("Not a single APK ({}): {}", file.getFileName(), e.getMessage());
        }
        // 2) Контейнер APKS/XAPK/APKM: метаданные base-APK.
        return inspectBundle(file);
    }

    private static ApkMetadata empty(boolean bundle) {
        return new ApkMetadata(null, null, null, null, null, bundle, 0, null, null, null);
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
                ExtractedIcon icon = null;
                try (ApkFile apkFile = new ApkFile(temp.toFile())) {
                    ApkMeta meta = apkFile.getApkMeta();
                    if (meta != null) {
                        pkg = meta.getPackageName();
                        appName = meta.getName();
                        versionName = meta.getVersionName();
                        versionCode = meta.getVersionCode() != null ? meta.getVersionCode().intValue() : null;
                    }
                    icon = readIcon(apkFile);
                }
                String signature = apkSignatureService.computeSignatureChecksum(temp.toFile());
                log.info("Bundle inspected: parts={}, base={}, pkg={}, version={}",
                        apkEntries.size(), SplitApkBundle.basename(baseEntry), pkg, versionName);
                return new ApkMetadata(pkg, appName, versionName, versionCode, signature,
                        true, apkEntries.size(), SplitApkBundle.guessArchType(apkEntries),
                        icon == null ? null : icon.bytes(), icon == null ? null : icon.ext());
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

    /**
     * Launcher-иконка приложения, извлечённая из APK.
     *
     * @param bytes байты изображения (PNG/JPEG/WebP)
     * @param ext   расширение файла без точки ({@code png}/{@code jpg}/{@code webp})
     */
    private record ExtractedIcon(byte[] bytes, String ext) {
    }

    /**
     * Извлекает launcher-иконку: выбирает запись с максимальной плотностью, которая является
     * отдельным файлом ({@code isFile()}) и у которой есть байты. Adaptive-icon (XML-ссылка,
     * {@code isFile()==false}) пропускается. Недоверенный ввод: размер ограничен
     * {@link #MAX_ICON_BYTES}, тип подтверждается magic bytes. При любой проблеме возвращает
     * {@code null} — загрузка APK из-за иконки падать не должна ({@code 04-security-mdm.md} §2).
     */
    private ExtractedIcon readIcon(ApkFile apkFile) {
        try {
            List<IconFace> icons = apkFile.getAllIcons();
            byte[] bestData = null;
            int bestDensity = Integer.MIN_VALUE;
            for (IconFace face : icons) {
                // ВАЖНО: у adaptive-icon (`mipmap-anydpi-v21/...xml`) `apk-parser` бросает
                // исключение уже на `isFile()`/`getData()`. Одна такая запись не должна
                // обнулять всю иконку: APK с adaptive-icon обязан получить свой PNG.
                byte[] data;
                int density;
                try {
                    if (face == null || !face.isFile()) {
                        continue;
                    }
                    data = face.getData();
                    density = face instanceof Icon icon ? icon.getDensity() : 0;
                } catch (Exception e) {
                    log.debug("Skipping unreadable icon face: {}", e.getMessage());
                    continue;
                }
                if (data == null || data.length == 0 || data.length > MAX_ICON_BYTES) {
                    continue;
                }
                if (bestData == null || density > bestDensity) {
                    bestData = data;
                    bestDensity = density;
                }
            }
            if (bestData == null) {
                return null;
            }
            String ext = detectImageExt(bestData);
            if (ext == null) {
                return null;
            }
            return new ExtractedIcon(bestData, ext);
        } catch (Exception e) {
            log.debug("Icon extraction skipped: {}", e.getMessage());
            return null;
        }
    }

    /** Определяет расширение изображения по magic bytes (PNG/JPEG/WebP), иначе {@code null}. */
    private static String detectImageExt(byte[] data) {
        if (isPng(data)) {
            return "png";
        }
        if (isJpeg(data)) {
            return "jpg";
        }
        if (isWebp(data)) {
            return "webp";
        }
        return null;
    }

    private static boolean isPng(byte[] d) {
        return d.length >= 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G';
    }

    private static boolean isJpeg(byte[] d) {
        return d.length >= 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF;
    }

    private static boolean isWebp(byte[] d) {
        return d.length >= 12 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F'
                && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P';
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
