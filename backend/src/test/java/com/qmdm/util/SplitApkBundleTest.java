package com.qmdm.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты логики split-пакетов ({@link SplitApkBundle}) — APKS / XAPK / APKM.
 *
 * <p>Проверяется ровно то, от чего зависит и метаданные в панели, и установка на устройстве:
 * определение формата, выбор base-APK (манифест → эвристики), защита от Zip Slip и лимиты.
 */
class SplitApkBundleTest {

    private static final String XAPK_MANIFEST = """
            {
              "package_name": "com.example.app",
              "version_name": "3.4.5",
              "version_code": "3405",
              "split_apks": [
                {"file": "com.example.app.apk", "id": "base"},
                {"file": "config.arm64_v8a.apk", "id": "config.arm64_v8a"},
                {"file": "config.ru.apk", "id": "config.ru"}
              ]
            }
            """;

    private static final String SAI_V2_MANIFEST = """
            {
              "apk_package_name": "com.example.game",
              "version_name": "1.2",
              "version_code": "102",
              "split_apks": [
                {"file": "0.apk", "id": "base"},
                {"file": "1.apk", "id": "config.arm64_v8a"}
              ]
            }
            """;

    // ------------------------------------------------------------------ формат

    @Test
    @DisplayName("Расширения контейнеров: apks/xapk/apkm (регистр и query не мешают)")
    void bundleExtensionsDetected() {
        assertTrue(SplitApkBundle.isBundleName("app.apks"));
        assertTrue(SplitApkBundle.isBundleName("App.XAPK"));
        assertTrue(SplitApkBundle.isBundleName("game.apkm"));
        assertTrue(SplitApkBundle.isBundleName("https://host/files/apk/x.xapk?t=1"));
        assertFalse(SplitApkBundle.isBundleName("app.apk"));
        assertFalse(SplitApkBundle.isBundleName("archive.zip"));
        assertFalse(SplitApkBundle.isBundleName("noextension"));
        assertFalse(SplitApkBundle.isBundleName(null));
    }

    @Test
    @DisplayName("ZIP-магия распознаётся, мусор — нет")
    void zipMagicDetected() {
        assertTrue(SplitApkBundle.isZipMagic(new byte[]{0x50, 0x4B, 0x03, 0x04}));
        assertTrue(SplitApkBundle.isZipMagic(new byte[]{0x50, 0x4B, 0x05, 0x06}));
        assertFalse(SplitApkBundle.isZipMagic(new byte[]{0x50, 0x4B, 0x01, 0x02}));
        assertFalse(SplitApkBundle.isZipMagic(new byte[]{0x00}));
        assertFalse(SplitApkBundle.isZipMagic(null));
    }

    // ------------------------------------------------------------------ манифест

    @Test
    @DisplayName("manifest.json (XAPK): метаданные и split-id-ы читаются")
    void xapkManifestParsed() {
        SplitApkBundle.BundleManifest manifest = SplitApkBundle.parseManifest(XAPK_MANIFEST);
        assertEquals("com.example.app", manifest.packageName());
        assertEquals("3.4.5", manifest.versionName());
        assertEquals(3405, manifest.versionCode());
        assertEquals("base", manifest.splitIdByFile().get("com.example.app.apk"));
        assertEquals("config.arm64_v8a", manifest.splitIdByFile().get("config.arm64_v8a.apk"));
    }

    @Test
    @DisplayName("meta.sai_v2.json (APKM): другое имя пакета и version_code строкой")
    void saiV2ManifestParsed() {
        SplitApkBundle.BundleManifest manifest = SplitApkBundle.parseManifest(SAI_V2_MANIFEST);
        assertEquals("com.example.game", manifest.packageName());
        assertEquals(102, manifest.versionCode());
        assertEquals("base", manifest.splitIdByFile().get("0.apk"));
    }

    @Test
    @DisplayName("Битый/пустой манифест не бросает исключение")
    void brokenManifestIsSafe() {
        assertTrue(SplitApkBundle.parseManifest("{not json").isEmpty());
        assertTrue(SplitApkBundle.parseManifest("").isEmpty());
        assertTrue(SplitApkBundle.parseManifest(null).isEmpty());
    }

    // ------------------------------------------------------------------ base

    @Test
    @DisplayName("Base берётся из manifest.json (id=base), а не по имени")
    void baseFromManifestWins() {
        List<String> entries = List.of("com.example.app.apk", "config.arm64_v8a.apk", "config.ru.apk");
        assertEquals("com.example.app.apk",
                SplitApkBundle.pickBaseEntry(entries, Map.of(), List.of(XAPK_MANIFEST)));
    }

    @Test
    @DisplayName("Обфусцированные APKM (0.apk/1.apk) без манифеста: base — самая крупная часть")
    void obfuscatedBundleWithoutManifestUsesLargest() {
        List<String> entries = List.of("0.apk", "1.apk", "2.apk");
        Map<String, Long> sizes = Map.of("0.apk", 5_000_000L, "1.apk", 100_000L, "2.apk", 20_000L);
        assertEquals("0.apk", SplitApkBundle.pickBaseEntry(entries, sizes, List.of()));
    }

    @Test
    @DisplayName("APKS (bundletool): base-master.apk — это base, base-arm64_v8a.apk — split")
    void apksBundletoolNaming() {
        List<String> entries = List.of("splits/base-master.apk", "splits/base-arm64_v8a.apk");
        assertEquals("splits/base-master.apk", SplitApkBundle.pickBaseEntry(entries, Map.of(), List.of()));
        assertTrue(SplitApkBundle.isSplitEntryName("splits/base-arm64_v8a.apk"));
        assertFalse(SplitApkBundle.isSplitEntryName("splits/base-master.apk"));
    }

    @Test
    @DisplayName("Единственная не-split запись среди splits — это base")
    void singleNonSplitIsBase() {
        List<String> entries = List.of("com.foo.apk", "config.xxhdpi.apk", "config.en.apk");
        assertEquals("com.foo.apk", SplitApkBundle.pickBaseEntry(entries, Map.of(), List.of()));
    }

    @Test
    @DisplayName("Пустой контейнер → base не определён")
    void emptyBundleHasNoBase() {
        assertNull(SplitApkBundle.pickBaseEntry(List.of(), Map.of(), List.of()));
    }

    // ------------------------------------------------------------------ безопасность

    @Test
    @DisplayName("Zip Slip: имена с .., абсолютные и управляющие символы отклоняются")
    void unsafeEntryNamesRejected() {
        assertFalse(SplitApkBundle.isSafeEntryName("../escape.apk"));
        assertFalse(SplitApkBundle.isSafeEntryName("a/../../b.apk"));
        assertFalse(SplitApkBundle.isSafeEntryName("/etc/passwd"));
        assertFalse(SplitApkBundle.isSafeEntryName("C:/windows/x.apk"));
        assertFalse(SplitApkBundle.isSafeEntryName("a//b.apk"));
        assertFalse(SplitApkBundle.isSafeEntryName("bad\u0000.apk"));
        assertFalse(SplitApkBundle.isSafeEntryName(""));
        assertFalse(SplitApkBundle.isSafeEntryName(null));
        assertTrue(SplitApkBundle.isSafeEntryName("splits/base.apk"));
        assertTrue(SplitApkBundle.isSafeEntryName("config.arm64_v8a.apk"));
    }

    // ------------------------------------------------------------------ архитип

    @Test
    @DisplayName("Архитип: одна ABI — она; несколько — universal; нет — null")
    void archTypeGuessed() {
        assertEquals("arm64", SplitApkBundle.guessArchType(List.of("base.apk", "config.arm64_v8a.apk")));
        assertEquals("universal", SplitApkBundle.guessArchType(
                List.of("config.arm64_v8a.apk", "config.x86_64.apk")));
        assertNull(SplitApkBundle.guessArchType(List.of("base.apk", "config.ru.apk")));
        assertNull(SplitApkBundle.guessArchType(null));
    }
}
