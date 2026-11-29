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
 * Чистая логика применения киоска по команде сервера (действия геозон {@code ENABLE_KIOSK}
 * и {@code DISABLE_KIOSK}).
 *
 * <p><b>Зачем отдельный класс.</b> Киоск уже переключается клиентом при отрисовке рабочего стола
 * (по полю {@code kioskMode} конфигурации). Команда сервера лишь меняет «требуется ли киоск»
 * (см. {@code SettingsHelper#setKioskOverride}), поэтому решение о действии должно приниматься
 * <b>в одном месте</b> — иначе появились бы две расходящиеся реализации режима.
 *
 * <p>Класс не зависит от Android: он покрыт обычным JVM-тестом (паттерн {@code FileAccessPolicy},
 * {@code RemoteControlPolicy}).
 */
public final class KioskCommandPolicy {

    /** Что нужно сделать с киоском. */
    public enum Action {
        /** Запустить COSU-режим с основным приложением из конфигурации. */
        START,
        /** Киоск уже идёт, а основное приложение — сам лаунчер: обновить список приложений. */
        UPDATE_ALLOWED_APPS,
        /** Выйти из lock task (и вернуть пользователя на системный рабочий стол). */
        UNLOCK,
        /** Делать нечего. */
        NONE
    }

    private KioskCommandPolicy() {
    }

    /**
     * Решает, что делать с киоском в текущем состоянии.
     *
     * @param kioskRequired требуется ли киоск ({@code ProUtils.kioskModeRequired})
     * @param mainApp       пакет основного приложения из конфигурации (может быть пустым)
     * @param ownPackage    пакет самого лаунчера
     * @param kioskRunning  идёт ли уже lock task ({@code ProUtils.isKioskModeRunning})
     * @return требуемое действие
     */
    public static Action decide(boolean kioskRequired, String mainApp, String ownPackage,
                               boolean kioskRunning) {
        String app = mainApp == null ? "" : mainApp.trim();

        if (!kioskRequired) {
            // Киоск не требуется: если он идёт — выходим, иначе ничего не делаем.
            return kioskRunning ? Action.UNLOCK : Action.NONE;
        }

        if (app.isEmpty()) {
            // Нечем запускать: та же политика, что и в логе
            // «Kiosk mode disabled: please setup the main app!».
            return Action.NONE;
        }

        if (app.equals(ownPackage) && kioskRunning) {
            // Киоск на самом лаунчере уже запущен — достаточно обновить список приложений.
            return Action.UPDATE_ALLOWED_APPS;
        }

        return Action.START;
    }
}
