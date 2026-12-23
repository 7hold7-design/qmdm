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

    /** Что произошло с настройкой на устройстве после записи. */
    public enum ApplyOutcome {
        /** Значение на устройстве совпало с запрошенным — политика действует. */
        EFFECTIVE,
        /**
         * Запись пропущена платформой: активен {@code maximumTimeToLock}
         * (см. {@link #lockTimeoutBlocksStayOn}).
         */
        SKIPPED_BY_LOCK_TIMEOUT,
        /** Значение не совпало по иной причине. */
        MISMATCH,
        /** Прочитать фактическое значение не удалось — судить не о чем. */
        UNKNOWN
    }

    /**
     * Мешает ли заданный тайм-аут блокировки экрана записи {@code STAY_ON_WHILE_PLUGGED_IN}.
     *
     * <p><b>Почему это отдельная проверка.</b> Ветка {@code setGlobalSetting} в
     * {@code DevicePolicyManagerService} <b>молча возвращается, ничего не записав</b>, если у админа
     * задан {@code setMaximumTimeToLock(t)} и {@code 0 < t < Long.MAX_VALUE}: исключения нет, панель
     * о расхождении не узнаёт, а «Держать экран включённым» просто не действует. Это тот же
     * класс ошибки, что «молчаливый игнор» неизвестного ключа ограничения.
     *
     * <p>Значение {@code 0} и отсутствие тайм-аута платформа сводит к {@code Long.MAX_VALUE}
     * («админ не участвует») — записи они не мешают, поэтому {@code null}/{@code 0}/
     * {@code Long.MAX_VALUE} дают {@code false}.
     *
     * @param maxTimeToLockMs действующий тайм-аут блокировки экрана или {@code null}, если прочитать не удалось
     */
    public static boolean lockTimeoutBlocksStayOn(Long maxTimeToLockMs) {
        return maxTimeToLockMs != null && maxTimeToLockMs > 0 && maxTimeToLockMs < Long.MAX_VALUE;
    }

    /**
     * Сверяет запрошенное состояние с фактическим значением настройки на устройстве.
     *
     * @param enabled           запрошено ли «держать экран включённым»
     * @param actualValue       фактическое {@code Settings.Global.STAY_ON_WHILE_PLUGGED_IN}
     *                          ({@code null} — прочитать не удалось)
     * @param lockTimeoutActive активен ли {@code maximumTimeToLock}
     *                          (см. {@link #lockTimeoutBlocksStayOn})
     */
    public static ApplyOutcome evaluate(boolean enabled, Integer actualValue, boolean lockTimeoutActive) {
        if (actualValue == null) {
            // «Не смогли прочитать» — не отказ: выдавать это за неработающую политику нельзя.
            return ApplyOutcome.UNKNOWN;
        }
        int requested = enabled ? PLUGGED_ANY : 0;
        if (actualValue == requested) {
            return ApplyOutcome.EFFECTIVE;
        }
        return lockTimeoutActive ? ApplyOutcome.SKIPPED_BY_LOCK_TIMEOUT : ApplyOutcome.MISMATCH;
    }
}
