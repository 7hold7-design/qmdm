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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import kz.qurity.mdm.launcher.json.Application;

/**
 * Чистая политика «отключить (приостановить) скрытые приложения» (V59, флаг
 * {@code suspendHiddenApps}).
 *
 * <p><b>Зачем отдельный класс.</b> Решение принимает {@code helper/AppSuspendManager}, вызывая
 * {@code DevicePolicyManager.setPackagesSuspended}. Ошибка в наборе означает либо «bloatware
 * продолжает работать в фоне» (цель политики не достигнута), либо — что опаснее — приостанов
 * критичного для работы устройства пакета (HOME-лаунчер, клавиатура, SystemUI), после которого
 * устройство становится неуправляемым. Поэтому правило вынесено в обычный JVM-класс и покрыто
 * тестами (паттерн {@link AppHidePolicy}, {@link AppLaunchPolicy}).
 *
 * <p><b>Инвариант один:</b> приостанавливается <b>ровно тот же</b> набор, что и скрывается
 * ({@link AppHidePolicy#desiredHidden}) — поэтому никогда-лист и проверка критичных пакетов
 * переиспользуются, а не дублируются (новый «свой» список неминуемо разошёлся бы с
 * {@code AppHidePolicy}). При выключенном флаге набор пуст: приложения только скрываются
 * (поведение V57 сохраняется).
 */
public final class AppSuspendPolicy {

    private AppSuspendPolicy() {
        // утилитный класс
    }

    /**
     * Набор пакетов к приостанову.
     *
     * <p>Флаг выключен — пустое множество (только скрытие). Флаг включён — набор скрытия
     * ({@link AppHidePolicy#desiredHidden}): приложения с отметкой {@code hidden}, за вычетом
     * критичных пакетов (свой пакет, текущий HOME, текущая клавиатура, SystemUI, GSF, «Настройки»,
     * установщик, permission controller, {@code android}).
     */
    public static Set<String> desiredSuspended(List<Application> applications, boolean suspendHidden,
                                               String ownPackage, String homePackage, String imePackage) {
        if (!suspendHidden) {
            return new LinkedHashSet<>();
        }
        return AppHidePolicy.desiredHidden(applications, ownPackage, homePackage, imePackage);
    }

    /**
     * Пакеты к приостанову: {@code desired \ current}. Алгебра множеств — общая с политикой
     * скрытия ({@link AppHidePolicy#toHide}); отдельная реализация разошлась бы с ней.
     */
    public static Set<String> toSuspend(Set<String> current, Set<String> desired) {
        return AppHidePolicy.toHide(current, desired);
    }

    /**
     * Пакеты к возврату из приостанова: {@code current \ desired} — политика обратима
     * (снятие флага/отметки «скрыть» или удаление приложения из конфигурации).
     */
    public static Set<String> toUnsuspend(Set<String> current, Set<String> desired) {
        return AppHidePolicy.toUnhide(current, desired);
    }
}
