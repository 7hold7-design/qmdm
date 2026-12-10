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

import android.content.Context;
import android.content.pm.PackageInstaller;
import android.util.Log;

import kz.qurity.mdm.launcher.Const;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Установка split-пакетов приложений (APKS / XAPK / APKM).
 *
 * <p>Контейнер распаковывается <b>безопасно</b>: имя каждой записи проверяется
 * {@link SplitApkPolicy#isSafeEntryName(String)} (Zip Slip), соблюдаются лимиты числа записей
 * и суммарного распакованного размера (ZIP-бомба), имена файлов на диске и в сессии
 * формируются только из «безопасных» символов ({@link SplitApkPolicy#sanitizeName(String)}).
 *
 * <p>В сессию {@code PackageInstaller} base-часть пишется под именем {@code base.apk},
 * split-ы — под своими split-id: так определяет части конвенция установщиков (SAI, bundletool).
 * Base выбирается той же логикой, что и на сервере ({@link SplitApkPolicy#pickBaseEntry}) —
 * по манифесту контейнера, а при его отсутствии по именам частей.
 */
public class SplitApkUtils {

    /** Файлы-манифесты контейнеров: XAPK / SAI v2 (APKM) / APKM info. */
    private static final String[] BUNDLE_MANIFEST_NAMES = {"manifest.json", "meta.sai_v2.json", "info.json"};

    private SplitApkUtils() {
    }

    /** APK-часть контейнера: файл на диске + имя, под которым она попадёт в сессию установки. */
    public static final class ApkPart {
        public final File file;
        public final String sessionName;

        ApkPart(File file, String sessionName) {
            this.file = file;
            this.sessionName = sessionName;
        }
    }

    /**
     * Распаковывает контейнер и устанавливает его (base + splits) одной сессией.
     * Завершение установки приходит асинхронно в {@code ACTION_INSTALL_COMPLETE}.
     */
    public static void installBundle(Context context, File bundle, String packageName,
                                     InstallUtils.InstallErrorHandler errorHandler) {
        List<ApkPart> parts = null;
        try {
            parts = extract(context, bundle);
            if (parts == null || parts.isEmpty()) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Failed to unpack split package for " + packageName + " - ignoring installation");
                if (errorHandler != null) {
                    errorHandler.onInstallError();
                }
                return;
            }
            if (!install(context, parts, packageName) && errorHandler != null) {
                errorHandler.onInstallError();
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Split package install failed for " + packageName + ": " + e.getMessage());
            if (errorHandler != null) {
                errorHandler.onInstallError();
            }
        } finally {
            if (parts != null) {
                for (ApkPart part : parts) {
                    deleteRecursively(part.file);
                }
            }
        }
    }

    /** Открывает сессию {@code MODE_FULL_INSTALL} и записывает в неё все части. */
    public static boolean install(Context context, List<ApkPart> parts, String packageName) {
        long totalSize = 0;
        for (ApkPart part : parts) {
            totalSize += part.file.length();
        }
        Log.i(Const.LOG_TAG, "Installing split package " + packageName + " (" + parts.size() + " parts)");
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        if (packageName != null) {
            params.setAppPackageName(packageName);
        }
        params.setSize(totalSize);

        int sessionId;
        try {
            sessionId = installer.createSession(params);
        } catch (IOException e) {
            Log.w(Const.LOG_TAG, "createSession failed: " + e.getMessage());
            return false;
        }
        try {
            for (ApkPart part : parts) {
                writeToSession(sessionId, part, installer);
            }
            PackageInstaller.Session session = installer.openSession(sessionId);
            session.commit(InstallUtils.createIntentSender(context, sessionId, packageName));
            session.close();
            Log.i(Const.LOG_TAG, "Installation session committed");
            return true;
        } catch (Exception e) {
            try {
                installer.abandonSession(sessionId);
            } catch (Exception ignored) {
                // сессия могла быть уже закрыта — отказ не должен скрывать исходную ошибку
            }
            Log.w(Const.LOG_TAG, "PackageInstaller error: " + e.getMessage());
            return false;
        }
    }

    private static void writeToSession(int sessionId, ApkPart part, PackageInstaller installer) throws IOException {
        FileInputStream in = new FileInputStream(part.file);
        PackageInstaller.Session session = installer.openSession(sessionId);
        try {
            OutputStream out = session.openWrite(part.sessionName, 0, part.file.length());
            try {
                byte[] buffer = new byte[65536];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                session.fsync(out);
            } finally {
                out.close();
            }
        } finally {
            session.close();
            in.close();
        }
    }

    /**
     * Распаковывает APK-части контейнера во временный каталог (безопасно).
     * Возвращает {@code null} при отказе (не архив, пусто, превышены лимиты) — без исключений.
     */
    public static List<ApkPart> extract(Context context, File bundle) {
        File extractDir = new File(context.getExternalFilesDir(null), baseNameWithoutExtension(bundle.getName()));
        deleteRecursively(extractDir);
        if (!extractDir.mkdirs() && !extractDir.isDirectory()) {
            RemoteLogger.log(context, Const.LOG_WARN, "Cannot create extract dir for " + bundle.getName());
            return null;
        }
        List<String> apkEntries = new ArrayList<>();
        Map<String, Long> sizes = new LinkedHashMap<>();
        List<String> manifests = new ArrayList<>();
        long totalUncompressed = 0;
        int obbCount = 0;
        try {
            ZipFile zip = new ZipFile(bundle);
            try {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                int count = 0;
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (++count > SplitApkPolicy.MAX_ENTRIES) {
                        RemoteLogger.log(context, Const.LOG_WARN, "Too many entries in " + bundle.getName());
                        return null;
                    }
                    String name = entry.getName();
                    if (!SplitApkPolicy.isSafeEntryName(name)) {
                        RemoteLogger.log(context, Const.LOG_WARN, "Skipping unsafe archive entry: " + name);
                        continue;
                    }
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".apk")) {
                        long size = Math.max(entry.getSize(), 0L);
                        totalUncompressed += size;
                        if (totalUncompressed > SplitApkPolicy.MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            RemoteLogger.log(context, Const.LOG_WARN, "Archive too large: " + bundle.getName());
                            return null;
                        }
                        apkEntries.add(name);
                        sizes.put(name, size);
                    } else if (lower.endsWith(".obb")) {
                        obbCount++;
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
                if (apkEntries.isEmpty()) {
                    return null;
                }
                String baseEntry = SplitApkPolicy.pickBaseEntry(apkEntries, sizes, manifests);
                Map<String, String> splitIds = new LinkedHashMap<>();
                for (String json : manifests) {
                    splitIds.putAll(SplitApkPolicy.splitIdsFromJson(json));
                }
                List<ApkPart> parts = new ArrayList<>();
                Set<String> usedNames = new HashSet<>();
                usedNames.add(SplitApkPolicy.BASE_FILE_NAME.toLowerCase(Locale.ROOT));
                for (String entryName : apkEntries) {
                    ZipEntry entry = zip.getEntry(entryName);
                    if (entry == null) {
                        continue;
                    }
                    String writeName;
                    if (entryName.equals(baseEntry)) {
                        writeName = SplitApkPolicy.BASE_FILE_NAME;
                    } else {
                        String preferred = SplitApkPolicy.splitWriteName(entryName,
                                splitIds.get(SplitApkPolicy.normalizeEntry(entryName)));
                        writeName = preferred;
                        int suffix = 1;
                        while (usedNames.contains(writeName.toLowerCase(Locale.ROOT))) {
                            suffix++;
                            writeName = suffixedName(preferred, suffix);
                        }
                    }
                    usedNames.add(writeName.toLowerCase(Locale.ROOT));
                    File target = new File(extractDir, writeName);
                    copyEntry(zip, entry, target);
                    parts.add(new ApkPart(target, writeName));
                }
                if (obbCount > 0) {
                    RemoteLogger.log(context, Const.LOG_WARN, "Split package contains " + obbCount
                            + " OBB resource(s); OBB delivery is not supported, they are not installed");
                }
                return parts;
            } finally {
                zip.close();
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Failed to unpack " + bundle.getName() + ": " + e.getMessage());
            return null;
        }
    }

    /** Читает из архива текстовый файл-манифест с ограничением по размеру. */
    private static String readText(ZipFile zip, ZipEntry entry) {
        try {
            InputStream in = zip.getInputStream(entry);
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int total = 0;
                int read;
                while ((read = in.read(buffer)) > 0) {
                    total += read;
                    if (total > SplitApkPolicy.MAX_MANIFEST_BYTES) {
                        break;
                    }
                    out.write(buffer, 0, read);
                }
                return out.toString(StandardCharsets.UTF_8.name());
            } finally {
                in.close();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static void copyEntry(ZipFile zip, ZipEntry entry, File target) throws IOException {
        InputStream in = zip.getInputStream(entry);
        try {
            OutputStream out = new FileOutputStream(target);
            try {
                byte[] buffer = new byte[65536];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }

    /** Уникализирует имя части: {@code config.arm64_v8a.apk} → {@code config.arm64_v8a_2.apk}. */
    private static String suffixedName(String name, int suffix) {
        if (name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            return name.substring(0, name.length() - 4) + "_" + suffix + ".apk";
        }
        return name + "_" + suffix;
    }

    /** Имя каталога распаковки: имя контейнера без расширения, только безопасные символы. */
    private static String baseNameWithoutExtension(String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return "split-package";
        }
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        String safe = SplitApkPolicy.sanitizeName(base);
        return safe.isEmpty() ? "split-package" : safe;
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
