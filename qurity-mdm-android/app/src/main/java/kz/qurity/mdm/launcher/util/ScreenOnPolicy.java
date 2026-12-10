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

/**
 * Политика «экран всегда включён, пока устройство на зарядке».
 *
 * <p><b>Что это.</b> Значение системной настройки
 * {@code Settings.Global.STAY_ON_WHILE_PLUGGED_IN} — это <b>битовая маска</b> источников питания,
 * при наличии которых экран не гасится. Маска собирается из констант
 * {@code android.os.BatteryManager.BATTERY_PLUGGED_*} (значения — часть ABI платформы и не менялись
 * с API 1/17), поэтому здесь они продублированы как обычные числа: класс остаётся чистой логикой
 * без зависимостей от Android и проверяется JVM-тестами (по образцу {@link FileAccessPolicy}).
 *
 * <p><b>Почему отдельный класс.</b> Решение «какое значение писать» вынесено из Android-кода
 * ({@link Utils#setStayOnWhilePluggedIn}) — там остаются только вызов Device Policy API и обработка
 * ошибок. Так политику можно проверить тестом, не поднимая устройство.
 */
public final class ScreenOnPolicy {

    /** {@code BatteryManager.BATTERY_PLUGGED_AC} — зарядка от сети. */
    public static final int BATTERY_PLUGGED_AC = 1;

    /** {@code BatteryManager.BATTERY_PLUGGED_USB} — питание по USB. */
    public static final int BATTERY_PLUGGED_USB = 2;

    /** {@code BatteryManager.BATTERY_PLUGGED_WIRELESS} — беспроводная зарядка. */
    public static final int BATTERY_PLUGGED_WIRELESS = 4;

    /** «Любой источник питания»: сеть + USB + беспроводная зарядка. */
    public static final int PLUGGED_ANY =
            BATTERY_PLUGGED_AC | BATTERY_PLUGGED_USB | BATTERY_PLUGGED_WIRELESS;

    private ScreenOnPolicy() {
        // утилитный класс
    }

    /**
     * Значение для {@code Settings.Global.STAY_ON_WHILE_PLUGGED_IN}.
     *
     * @param enabled {@code true} — держать экран включённым при любом источнике питания;
     *                {@code false} — снять политику (штатное засыпание)
     * @return {@code "7"} (любой источник) или {@code "0"} (снять)
     */
    public static String stayOnWhilePluggedInValue(boolean enabled) {
        return enabled ? String.valueOf(PLUGGED_ANY) : "0";
    }
}
