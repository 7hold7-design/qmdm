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

package kz.qurity.mdm.launcher.pro;

/**
 * Чистая логика маски разрешённых системных возможностей lock task (Android 9+, API 28).
 *
 * <p>Единый источник истины для маски: используется и запуском киоска
 * ({@code ProUtils.startCosuKioskMode}), и экраном блокировки (для восстановления
 * возможностей при разблокировке). Раньше логика была продублирована внутри
 * {@code startCosuKioskMode}, и при расхождении копий экран блокировки «возвращал» бы
 * пользователю не те настройки.
 *
 * <p><b>Почему класс без Android-зависимостей.</b> Значения констант намеренно объявлены
 * локально (а не взяты из {@code DevicePolicyManager}), чтобы логику можно было покрыть
 * обычным JVM-тестом — как {@code SecurityPolicyManager.shouldInstallCa} в этом проекте.
 * Значения ОБЯЗАНЫ совпадать с платформенными {@code DevicePolicyManager.LOCK_TASK_FEATURE_*}.
 */
public final class KioskFeaturePolicy {

    // Соответствие DevicePolicyManager.LOCK_TASK_FEATURE_* (API 28):
    //   NONE = 0, SYSTEM_INFO = 1, NOTIFICATIONS = 2, HOME = 4,
    //   OVERVIEW = 8, GLOBAL_ACTIONS = 16, KEYGUARD = 32
    public static final int FEATURE_NONE = 0;
    public static final int FEATURE_SYSTEM_INFO = 1;
    public static final int FEATURE_NOTIFICATIONS = 2;
    public static final int FEATURE_HOME = 4;
    public static final int FEATURE_OVERVIEW = 8;
    public static final int FEATURE_GLOBAL_ACTIONS = 16;
    public static final int FEATURE_KEYGUARD = 32;

    private KioskFeaturePolicy() {
    }

    /**
     * Собирает маску: начинаем с «всё выключено» и включаем только разрешённое
     * (иначе, например, кнопка «Недавние» осталась бы доступной).
     *
     * <p>{@code blockPowerButton} — ОБРАТНАЯ семантика поля {@code kioskLockButtons}:
     * {@code true} означает «заблокировать кнопку питания», поэтому диалог питания
     * ({@code GLOBAL_ACTIONS}) НЕ разрешается.
     */
    public static int features(boolean home, boolean recents, boolean notifications,
                               boolean systemInfo, boolean keyguard, boolean blockPowerButton) {
        int features = FEATURE_NONE;
        if (home) {
            features |= FEATURE_HOME;
        }
        if (recents) {
            features |= FEATURE_OVERVIEW;
        }
        if (notifications) {
            features |= FEATURE_NOTIFICATIONS;
        }
        if (systemInfo) {
            features |= FEATURE_SYSTEM_INFO;
        }
        if (keyguard) {
            features |= FEATURE_KEYGUARD;
        }
        if (!blockPowerButton) {
            features |= FEATURE_GLOBAL_ACTIONS;
        }
        return features;
    }
}
