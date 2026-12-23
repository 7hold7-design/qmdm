package com.qmdm.service.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты каталога ограничений экрана блокировки ({@link KeyguardFeatureCatalog}, V60).
 *
 * <p><b>Зачем.</b> Значение уходит в {@code setKeyguardDisabledFeatures} битовой <b>маской</b>:
 * ошибка в маске — это либо «панель показала галочку, а эффекта нет», либо выключенная не та
 * функция. Маски и уровни сверяются с <b>первоисточником</b> (числа в тесте совпадают с выводом
 * {@code javap -constants} по {@code android-36/android.jar} и {@code api-versions.xml}).
 */
class KeyguardFeatureCatalogTest {

    /** name → запись каталога (для сверки значений). */
    private static Map<String, KeyguardFeatureCatalog.Feature> byName() {
        Map<String, KeyguardFeatureCatalog.Feature> map = new HashMap<>();
        for (KeyguardFeatureCatalog.Feature feature : KeyguardFeatureCatalog.features()) {
            map.put(feature.name(), feature);
        }
        return map;
    }

    @Test
    @DisplayName("маски совпадают с платформенными KEYGUARD_DISABLE_* (javap, android-36)")
    void masksMatchPlatformConstants() {
        Map<String, KeyguardFeatureCatalog.Feature> map = byName();
        assertEquals(1, map.get("widgets_all").mask());
        assertEquals(2, map.get("secure_camera").mask());
        assertEquals(4, map.get("secure_notifications").mask());
        assertEquals(8, map.get("unredacted_notifications").mask());
        assertEquals(16, map.get("trust_agents").mask());
        assertEquals(32, map.get("fingerprint").mask());
        assertEquals(128, map.get("face").mask());
        assertEquals(256, map.get("iris").mask());
        assertEquals(416, map.get("biometrics").mask());   // 32 | 128 | 256
        assertEquals(512, map.get("shortcuts_all").mask());
    }

    @Test
    @DisplayName("уровни minApi совпадают с api-versions.xml")
    void levelsMatchPlatformMetadata() {
        Map<String, KeyguardFeatureCatalog.Feature> map = byName();
        assertEquals(17, map.get("widgets_all").minApi());
        assertEquals(17, map.get("secure_camera").minApi());
        assertEquals(21, map.get("secure_notifications").minApi());
        assertEquals(21, map.get("unredacted_notifications").minApi());
        assertEquals(21, map.get("trust_agents").minApi());
        assertEquals(21, map.get("fingerprint").minApi());
        assertEquals(28, map.get("face").minApi());
        assertEquals(28, map.get("iris").minApi());
        assertEquals(28, map.get("biometrics").minApi());
        assertEquals(34, map.get("shortcuts_all").minApi());
    }

    @Test
    @DisplayName("deprecated и вайлдкард-значения в каталог не входят")
    void deprecatedAndWildcardsAreExcluded() {
        Set<String> names = KeyguardFeatureCatalog.names();
        assertFalse(names.contains("remote_input"), "REMOTE_INPUT deprecated с API 33 — не предлагаем");
        assertFalse(names.contains("features_all"), "FEATURES_ALL — вайлдкард, не предлагаем");
        assertFalse(names.contains("features_none"), "FEATURES_NONE = «снять всё» (пустой набор)");
    }

    @Test
    @DisplayName("canonicalize: дедупликация, порядок каталога, отбрасывание неизвестных")
    void canonicalizeNormalizes() {
        assertEquals("secure_camera,secure_notifications",
                KeyguardFeatureCatalog.canonicalize(" secure_notifications , secure_camera "));
        assertEquals("secure_camera,secure_notifications",
                KeyguardFeatureCatalog.canonicalize("secure_notifications,secure_camera,secure_camera"));
        assertEquals("secure_camera",
                KeyguardFeatureCatalog.canonicalize("secure_camera,no_such_feature"));
        assertNull(KeyguardFeatureCatalog.canonicalize("no_such_feature"));
        assertNull(KeyguardFeatureCatalog.canonicalize(""));
        assertNull(KeyguardFeatureCatalog.canonicalize(null));
    }

    @Test
    @DisplayName("maskFor учитывает уровень API: недоступная фича не отправляется (K5)")
    void maskForFiltersByApiLevel() {
        assertEquals(2 | 4, KeyguardFeatureCatalog.maskForCsv("secure_camera,secure_notifications", 31));
        assertEquals(0, KeyguardFeatureCatalog.maskForCsv("shortcuts_all", 31));
        assertEquals(512, KeyguardFeatureCatalog.maskForCsv("shortcuts_all", 34));
        assertEquals(0, KeyguardFeatureCatalog.maskForCsv(null, 31));
    }

    @Test
    @DisplayName("biometrics разворачивается в fingerprint|face|iris")
    void biometricsIsComposite() {
        assertEquals(KeyguardFeatureCatalog.maskForCsv("fingerprint,face,iris", 31),
                KeyguardFeatureCatalog.maskForCsv("biometrics", 31));
    }

    @Test
    @DisplayName("validate даёт причину только для неизвестных значений")
    void validateReportsUnknownOnly() {
        assertNull(KeyguardFeatureCatalog.validate("secure_camera,biometrics"));
        assertTrue(KeyguardFeatureCatalog.validate("secure_camera,oops").contains("oops"));
        assertNull(KeyguardFeatureCatalog.validate(null));
    }
}
