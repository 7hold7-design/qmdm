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

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Детект root / незащищённой сборки ОС — чистая логика (ввод-вывод снаружи).
 *
 * <p><b>Зачем.</b> MDM управляет устройством привилегированно: рутованное устройство обходит
 * политики (подмена приложения, чтение данных, обход киоска). Факт root уходит в отчёт
 * безопасности (G9) → compliance-код {@code DEVICE_ROOTED}.
 *
 * <p><b>Почему только локальные признаки.</b> Play Integrity / SafetyNet требуют Google Play
 * Services, которых на закрытом корпоративном контуре нет: проверка «не работает» там, где
 * она нужнее всего. Локальные признаки (бинарник {@code su}, артефакты Magisk, пакеты
 * менеджеров root, {@code test-keys}/не-{@code user} сборка) доступны всегда и не зависят
 * от внешнего сервиса.
 *
 * <p><b>Решение отделено от Android:</b> {@link Signals} собирает вызывающий
 * ({@code SecurityPolicyManager}), а {@link #isRooted(Signals)} — чистая функция, поэтому
 * покрыта JVM-тестами без устройства.
 */
public final class RootPolicy {

    /** Пути, по которым присутствует бинарник {@code su} (стандартные для root-сборок). */
    public static final List<String> SU_PATHS = Collections.unmodifiableList(Arrays.asList(
            "/system/bin/su",
            "/system/xbin/su",
            // Magisk 24+ кладёт su именно здесь: проверено на RF8N90KMN9J
            // (`which su` → /system_ext/bin/su при установленном Magisk v31.1).
            "/system_ext/bin/su",
            "/system_ext/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/system/sbin/su",
            "/vendor/bin/su",
            "/system/app/Superuser.apk",
            "/system/app/SuperSU.apk",
            "/system/app/SuperSU/SuperSU.apk"));

    /** Артефакты Magisk (следы установки/модулей). */
    public static final List<String> MAGISK_PATHS = Collections.unmodifiableList(Arrays.asList(
            "/sbin/.magisk",
            "/data/adb/magisk",
            "/data/adb/modules",
            "/cache/.disable_magisk",
            "/dev/.magisk.unblock"));

    /** Известные пакеты менеджеров root. */
    public static final List<String> ROOT_PACKAGES = Collections.unmodifiableList(Arrays.asList(
            "com.topjohnwu.magisk",
            "eu.chainfire.supersu",
            "com.koushikdutta.superuser",
            "com.noshufou.android.su",
            "com.thirdparty.superuser",
            "com.yellowes.su",
            "com.kingroot.kinguser",
            "com.kingo.root",
            "com.zachspong.temprootremovejb",
            "com.ramdroid.appquarantine"));

    /** Признак тестовой подписи сборки ОС ({@code ro.build.tags}). */
    public static final String TEST_KEYS_TAG = "test-keys";

    /** Штатный тип пользовательской сборки ({@code ro.build.type}). */
    public static final String USER_BUILD_TYPE = "user";

    private RootPolicy() {
    }

    /**
     * Признаки, собранные на устройстве. Все поля — результат примитивных проверок
     * ({@code File.exists}, {@code PackageManager}, {@code Build}), чтобы решение
     * можно было проверить без Android.
     */
    public static final class Signals {
        /** Найден бинарник {@code su} по одному из {@link #SU_PATHS}. */
        public final boolean suBinary;
        /** Найдены артефакты Magisk. */
        public final boolean magiskArtifacts;
        /** Установлен пакет менеджера root. */
        public final boolean rootPackage;
        /** В тегах сборки есть {@code test-keys}. */
        public final boolean testKeys;
        /** {@code Build.TYPE} (обычно {@code user}/{@code userdebug}/{@code eng}). */
        public final String buildType;

        public Signals(boolean suBinary, boolean magiskArtifacts, boolean rootPackage,
                       boolean testKeys, String buildType) {
            this.suBinary = suBinary;
            this.magiskArtifacts = magiskArtifacts;
            this.rootPackage = rootPackage;
            this.testKeys = testKeys;
            this.buildType = buildType;
        }
    }

    /**
     * Считается ли устройство рутованным / незащищённым.
     *
     * <p>Любой из признаков достаточен: наличие {@code su}, следы Magisk, пакет менеджера root,
     * тестовая подпись сборки или не-{@code user} тип сборки ({@code userdebug}/{@code eng} —
     * отладочные образы, где {@code adb root} доступен).
     */
    public static boolean isRooted(Signals signals) {
        if (signals == null) {
            return false;
        }
        if (signals.suBinary || signals.magiskArtifacts || signals.rootPackage || signals.testKeys) {
            return true;
        }
        String type = signals.buildType == null ? "" : signals.buildType.trim().toLowerCase(Locale.ROOT);
        return !type.isEmpty() && !USER_BUILD_TYPE.equals(type);
    }

    /** Содержат ли теги сборки признак {@code test-keys}. */
    public static boolean containsTestKeys(String buildTags) {
        return buildTags != null && buildTags.toLowerCase(Locale.ROOT).contains(TEST_KEYS_TAG);
    }

    /** Является ли имя пакета известным менеджером root. */
    public static boolean isKnownRootPackage(String packageName) {
        if (packageName == null) {
            return false;
        }
        String pkg = packageName.trim().toLowerCase(Locale.ROOT);
        for (String known : ROOT_PACKAGES) {
            if (known.equals(pkg)) {
                return true;
            }
        }
        return false;
    }
}
