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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import kz.qurity.mdm.launcher.json.Application;

/**
 * Чистая политика «скрыть приложение на устройстве под Device Owner» (V57).
 *
 * <p><b>Зачем отдельный класс.</b> Решение принимает {@code helper/AppHideManager}, вызывая
 * {@code DevicePolicyManager.setApplicationHidden}. Ошибка здесь означает либо «системное
 * приложение осталось в киоске», либо — что опаснее — скрытие критичного для работы
 * устройства пакета (HOME-лаунчер, клавиатура, SystemUI), после которого устройство
 * становится неуправляемым. Поэтому логика вынесена из Android-кода и покрыта обычным
 * JVM-тестом (паттерн {@link AppLaunchPolicy}, {@link FileAccessPolicy}).
 *
 * <p><b>Два инварианта.</b>
 * <ol>
 *   <li>критичные пакеты скрывать нельзя никогда — зеркало {@link AppLaunchPolicy#isAlwaysAllowed},
 *       дополнительно исключён текущий HOME (лаунчер);</li>
 *   <li>политика обратима: {@link #toUnhide} возвращает приложения, снятые с отметки «скрыть»
 *       (в т.ч. удалённые из конфигурации), чтобы скрытие не «залипало» на устройстве.</li>
 * </ol>
 */
public final class AppHidePolicy {

    /** Пакет System UI — скрывать нельзя (сломается весь интерфейс). */
    public static final String SYSTEM_UI_PACKAGE = "com.android.systemui";
    /** Сервисы Google — скрывать нельзя (push/аккаунты/FCM). */
    public static final String GSF_PACKAGE = "com.google.android.gsf";
    /** Системные «Настройки». */
    public static final String SETTINGS_PACKAGE = "com.android.settings";

    /**
     * Пакеты, которые НИКОГДА не скрываются (иначе устройство станет неуправляемым):
     * SystemUI, GSF, «Настройки», установщик пакетов, контроллер разрешений и системный
     * «android». Константы зеркалят {@code AppLaunchPolicy.ALWAYS_ALLOWED}.
     */
    private static final Set<String> NEVER_HIDE = new HashSet<>(Arrays.asList(
            SYSTEM_UI_PACKAGE,
            GSF_PACKAGE,
            SETTINGS_PACKAGE,
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "android"
    ));

    private AppHidePolicy() {
        // утилитный класс
    }

    /**
     * Критичный пакет, который скрывать нельзя: свой лаунчер, текущий HOME, текущая клавиатура
     * и системный минимум ({@link #NEVER_HIDE}). {@code null}/пусто трактуется как «не скрывать».
     */
    public static boolean isProtected(String pkg, String ownPackage, String homePackage, String imePackage) {
        if (pkg == null || pkg.isEmpty()) {
            return true;
        }
        if (pkg.equals(ownPackage) || pkg.equals(homePackage) || pkg.equals(imePackage)) {
            return true;
        }
        return NEVER_HIDE.contains(pkg);
    }

    /**
     * Набор пакетов, которые нужно скрыть: приложения из конфигурации с отметкой {@code hidden},
     * за вычетом критичных ({@link #isProtected}) и пустых значений.
     */
    public static Set<String> desiredHidden(List<Application> applications,
                                            String ownPackage, String homePackage, String imePackage) {
        Set<String> desired = new LinkedHashSet<>();
        if (applications == null) {
            return desired;
        }
        for (Application application : applications) {
            if (application == null || !application.isHidden()) {
                continue;
            }
            String pkg = application.getPkg();
            if (pkg == null || pkg.trim().isEmpty()) {
                continue;
            }
            pkg = pkg.trim();
            if (isProtected(pkg, ownPackage, homePackage, imePackage)) {
                continue;
            }
            desired.add(pkg);
        }
        return desired;
    }

    /** Пакеты к скрытию: {@code desired \ current}. */
    public static Set<String> toHide(Set<String> current, Set<String> desired) {
        Set<String> result = new LinkedHashSet<>();
        if (desired != null) {
            for (String pkg : desired) {
                if (current == null || !current.contains(pkg)) {
                    result.add(pkg);
                }
            }
        }
        return result;
    }

    /** Пакеты к возврату: {@code current \ desired} (обратимость политики). */
    public static Set<String> toUnhide(Set<String> current, Set<String> desired) {
        Set<String> result = new LinkedHashSet<>();
        if (current != null) {
            for (String pkg : current) {
                if (desired == null || !desired.contains(pkg)) {
                    result.add(pkg);
                }
            }
        }
        return result;
    }

    /**
     * Пакеты, о которых нужно сообщить сейчас: {@code skipped \ reported}.
     *
     * <p><b>Зачем.</b> «Пакета нет на устройстве» — <b>состояние</b>, а не событие: оно не меняется
     * между синхронизациями конфигурации. Если писать о нём каждый раз, журнал устройства
     * заполняется одинаковыми строками (на Android 10 с пресетом, снятым с другой модели, это
     * 2 пакета × 2 политики каждые 15 минут), и настоящие сбои в нём теряются. Сообщаем один раз
     * на изменение — тот же приём, что в {@code AccessibilityServiceHelper}
     * («логируем только фактическое изменение»).
     *
     * <p>Алгебра — та же, что у {@link #toHide} ({@code desired \ current}): {@code skipped} без
     * тех, о которых уже писали.
     */
    public static Set<String> newlyReported(Set<String> reported, Set<String> skipped) {
        return toHide(reported, skipped);
    }
}
