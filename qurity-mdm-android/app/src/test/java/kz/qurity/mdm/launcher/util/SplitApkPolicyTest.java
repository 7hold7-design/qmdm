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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Тесты логики split-пакетов ({@link SplitApkPolicy}) — APKS / XAPK / APKM.
 *
 * <p>Ошибка здесь означает либо неустановленное приложение (неверно выбран base),
 * либо уязвимость Zip Slip (запись за пределы каталога распаковки) — см.
 * {@code 04-security-mdm.md} §2.
 */
public class SplitApkPolicyTest {

    private static final String XAPK_MANIFEST =
            "{\"package_name\":\"com.example.app\",\"version_name\":\"3.4.5\",\"version_code\":\"3405\","
                    + "\"split_apks\":[{\"file\":\"com.example.app.apk\",\"id\":\"base\"},"
                    + "{\"file\":\"config.arm64_v8a.apk\",\"id\":\"config.arm64_v8a\"}]}";

    private static final String OBFUSCATED_MANIFEST =
            "{\"apk_package_name\":\"com.example.game\","
                    + "\"split_apks\":[{\"file\":\"0.apk\",\"id\":\"base\"},"
                    + "{\"file\":\"1.apk\",\"id\":\"config.arm64_v8a\"}]}";

    @Test
    public void bundleFileNamesDetected() {
        assertTrue(SplitApkPolicy.isBundleFileName("app.apks"));
        assertTrue(SplitApkPolicy.isBundleFileName("App.XAPK"));
        assertTrue(SplitApkPolicy.isBundleFileName("game.apkm"));
        assertTrue(SplitApkPolicy.isBundleFileName("https://host/files/apk/x.xapk?t=1"));
        assertFalse(SplitApkPolicy.isBundleFileName("app.apk"));
        assertFalse(SplitApkPolicy.isBundleFileName("archive.zip"));
        assertFalse(SplitApkPolicy.isBundleFileName("noextension"));
        assertFalse(SplitApkPolicy.isBundleFileName(null));
    }

    @Test
    public void splitEntriesRecognized() {
        assertFalse(SplitApkPolicy.isSplitEntry("base.apk"));
        assertFalse(SplitApkPolicy.isSplitEntry("splits/base-master.apk"));
        assertFalse(SplitApkPolicy.isSplitEntry("com.example.app.apk"));
        assertTrue(SplitApkPolicy.isSplitEntry("splits/base-arm64_v8a.apk"));
        assertTrue(SplitApkPolicy.isSplitEntry("config.arm64_v8a.apk"));
        assertTrue(SplitApkPolicy.isSplitEntry("split_config.ru.apk"));
    }

    @Test
    public void baseTakenFromManifest() {
        List<String> entries = Arrays.asList("com.example.app.apk", "config.arm64_v8a.apk");
        assertEquals("com.example.app.apk", SplitApkPolicy.pickBaseEntry(
                entries, new HashMap<String, Long>(), Collections.singletonList(XAPK_MANIFEST)));
    }

    @Test
    public void obfuscatedBundleUsesManifestThenLargest() {
        List<String> entries = Arrays.asList("0.apk", "1.apk");
        assertEquals("0.apk", SplitApkPolicy.pickBaseEntry(
                entries, new HashMap<String, Long>(), Collections.singletonList(OBFUSCATED_MANIFEST)));

        Map<String, Long> sizes = new HashMap<>();
        sizes.put("0.apk", 5000000L);
        sizes.put("1.apk", 100000L);
        assertEquals("0.apk", SplitApkPolicy.pickBaseEntry(
                entries, sizes, Collections.<String>emptyList()));
    }

    @Test
    public void bundletoolNamingResolvesBase() {
        List<String> entries = Arrays.asList("splits/base-master.apk", "splits/base-arm64_v8a.apk");
        assertEquals("splits/base-master.apk", SplitApkPolicy.pickBaseEntry(
                entries, new HashMap<String, Long>(), Collections.<String>emptyList()));
    }

    @Test
    public void emptyBundleHasNoBase() {
        assertNull(SplitApkPolicy.pickBaseEntry(
                Collections.<String>emptyList(), new HashMap<String, Long>(), Collections.<String>emptyList()));
    }

    @Test
    public void entryNameFromManifestIsNormalized() {
        Map<String, String> ids = SplitApkPolicy.splitIdsFromJson(XAPK_MANIFEST);
        assertEquals("base", ids.get("com.example.app.apk"));
        assertEquals("config.arm64_v8a", ids.get("config.arm64_v8a.apk"));
        assertTrue(SplitApkPolicy.splitIdsFromJson("{broken").isEmpty());
    }

    @Test
    public void unsafeEntryNamesRejected() {
        assertFalse(SplitApkPolicy.isSafeEntryName("../escape.apk"));
        assertFalse(SplitApkPolicy.isSafeEntryName("a/../../b.apk"));
        assertFalse(SplitApkPolicy.isSafeEntryName("/etc/passwd"));
        assertFalse(SplitApkPolicy.isSafeEntryName("C:/windows/x.apk"));
        assertFalse(SplitApkPolicy.isSafeEntryName("a//b.apk"));
        assertFalse(SplitApkPolicy.isSafeEntryName(""));
        assertFalse(SplitApkPolicy.isSafeEntryName(null));
        assertTrue(SplitApkPolicy.isSafeEntryName("splits/base.apk"));
    }

    @Test
    public void sessionWriteNames() {
        assertEquals("base.apk", SplitApkPolicy.sessionWriteName("com.example.app.apk", "base"));
        assertEquals("base.apk", SplitApkPolicy.sessionWriteName("base.apk", null));
        assertEquals("config.arm64_v8a.apk",
                SplitApkPolicy.sessionWriteName("config.arm64_v8a.apk", "config.arm64_v8a"));
        // обфусцированное имя + split-id из манифеста → в сессию уходит split-id.
        // Вызывается именно splitWriteName: обфусцированное "1.apk" по имени не отличить
        // от base, поэтому base/split определяет pickBaseEntry, а не эвристика.
        assertEquals("config.arm64_v8a.apk", SplitApkPolicy.splitWriteName("1.apk", "config.arm64_v8a"));
        // без split-id остаётся имя записи
        assertEquals("config.ru.apk", SplitApkPolicy.splitWriteName("config.ru.apk", null));
        assertEquals("split.apk", SplitApkPolicy.splitWriteName("", null));
    }

    @Test
    public void sanitizeRemovesSeparators() {
        assertEquals("config.arm64_v8a.apk", SplitApkPolicy.sanitizeName("config.arm64_v8a.apk"));
        assertEquals("etcpasswd", SplitApkPolicy.sanitizeName("/etc/passwd"));
        assertEquals("", SplitApkPolicy.sanitizeName(".."));
        assertEquals("", SplitApkPolicy.sanitizeName(null));
    }
}
