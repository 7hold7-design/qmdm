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
 * Чистая логика привязки устройства к ICCID (per-device SIM-блокировка, V55) — без
 * Android-зависимостей, тестируется в JVM.
 *
 * <p>Устройство работает только с «своей» SIM: при несовпадении текущего ICCID(slot 0/1) с
 * привязанным значением показывается экран блокировки. Совпадение — «равно или начинается с»
 * (полный ICCID либо префикс), несколько значений задаются через запятую.
 *
 * <p><b>Безопасная деградация (обязательна):</b> пустое значение привязки — политика выключена
 * ({@link Decision#NO_ACTION}); ICCID недоступен ни на одном слоте (нет подписки/нет разрешения) —
 * тоже {@link Decision#NO_ACTION}, иначе устройство блокировалось бы ложно на каждом SIM-событии.
 * Блокировка ({@link Decision#LOCK}) возможна только когда ICCID прочитан и достоверно не совпал.
 */
public final class SimBindingPolicy {

    public enum Decision {
        /** Текущая SIM не соответствует привязке — нужно показать экран блокировки. */
        LOCK,
        /** Текущая SIM соответствует привязке — блокировку по SIM снять. */
        ALLOWED,
        /** Ничего не делать: политика выключена или данных для решения нет. */
        NO_ACTION
    }

    private SimBindingPolicy() {
    }

    /**
     * @param allowedIccid привязанное значение (CSV: полный ICCID или префикс);
     *                     {@code null}/пусто — политика выключена
     * @param currentIccids текущие ICCID слотов (0/1); элементы могут быть {@code null}
     */
    public static Decision decide(String allowedIccid, String... currentIccids) {
        if (allowedIccid == null || allowedIccid.trim().isEmpty()) {
            return Decision.NO_ACTION;
        }
        boolean hasData = false;
        for (String current : currentIccids) {
            if (current != null && !current.trim().isEmpty()) {
                hasData = true;
                break;
            }
        }
        if (!hasData) {
            return Decision.NO_ACTION;
        }
        for (String token : allowedIccid.split(",")) {
            String allowed = token.trim();
            if (allowed.isEmpty()) {
                continue;
            }
            for (String current : currentIccids) {
                if (current == null) {
                    continue;
                }
                String value = current.trim();
                if (!value.isEmpty() && (value.equals(allowed) || value.startsWith(allowed))) {
                    return Decision.ALLOWED;
                }
            }
        }
        return Decision.LOCK;
    }
}
