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
import java.util.List;
import java.util.Set;

import kz.qurity.mdm.launcher.json.Application;

/**
 * Чистая политика «запрет запуска приложений вне списка конфигурации» (V40).
 *
 * <p><b>Зачем отдельный класс.</b> Решение о блокировке принимает accessibility-сервис
 * ({@code CheckForegroundAppAccessibilityService}) при каждой смене foreground-приложения.
 * Ошибка здесь означает либо «чужое приложение осталось открытым», либо — что опаснее —
 * блокировку критичного для работы устройства пакета (SystemUI, клавиатура, HOME),
 * после которой устройство становится неуправляемым. Поэтому логика вынесена из Android-кода
 * и покрыта обычным JVM-тестом (паттерн {@code FileAccessPolicy}, {@code RestrictionPolicy}).
 *
 * <p><b>Правило «по умолчанию разрешено, если нечем запрещать».</b> Если список приложений
 * конфигурации пуст, блокировать нечего — возвращаем «не блокировать», иначе устройство
 * без настроенного списка оказалось бы полностью заблокированным.
 */
public final class AppLaunchPolicy {

    /** Пакет System UI — блокировать нельзя (сломается весь интерфейс). */
    public static final String SYSTEM_UI_PACKAGE = "com.android.systemui";
    /** Сервисы Google — блокировать нельзя (push/аккаунты/FCM). */
    public static final String GSF_PACKAGE = "com.google.android.gsf";
    /** Системные «Настройки» — блокировать нельзя (нужны администратору и системе). */
    public static final String SETTINGS_PACKAGE = "com.android.settings";

    /**
     * Пакеты, которые НИКОГДА не блокируются (иначе устройство станет неуправляемым):
     * SystemUI, GSF, системные «Настройки», установщик пакетов, контроллер разрешений
     * и системный «android». Константы зеркалят
     * {@code Const.SYSTEM_UI_PACKAGE_NAME}/{@code Const.GSF_PACKAGE_NAME}.
     *
     * <p><b>Почему «Настройки» — всегда разрешены (правило проекта, 2026-12-24).</b> Без доступа
     * к системным «Настройкам» администратор и система теряют точку управления устройством
     * (Wi-Fi/APN/версия/обновления). Ранее они открывались только в «админском» режиме; теперь
     * исключены безусловно — как системный минимум.
     */
    private static final Set<String> ALWAYS_ALLOWED = new HashSet<>(Arrays.asList(
            SYSTEM_UI_PACKAGE,
            GSF_PACKAGE,
            SETTINGS_PACKAGE,
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "android"
    ));

    private AppLaunchPolicy() {
        // утилитный класс
    }

    /**
     * Набор пакетов, разрешённых конфигурацией: приложения без пометки {@code remove}.
     * Пустые/некорректные значения отбрасываются.
     */
    public static Set<String> allowedPackagesFrom(List<Application> applications) {
        Set<String> allowed = new HashSet<>();
        if (applications == null) {
            return allowed;
        }
        for (Application application : applications) {
            if (application == null || application.isRemove()) {
                continue;
            }
            String pkg = application.getPkg();
            if (pkg != null && !pkg.trim().isEmpty()) {
                allowed.add(pkg.trim());
            }
        }
        return allowed;
    }

    /**
     * Критичный пакет, который блокировать нельзя: свой лаунчер, текущий HOME, любой другой
     * лаунчер устройства, текущая клавиатура и системный минимум ({@link #ALWAYS_ALLOWED}).
     *
     * @param launcherPackages пакеты всех найденных HOME-приложений (может быть {@code null})
     */
    public static boolean isAlwaysAllowed(String pkg, String ownPackage, String homePackage,
                                          String imePackage, Set<String> launcherPackages) {
        if (pkg == null || pkg.isEmpty()) {
            // Нет данных о пакете — трактуем как «не блокировать».
            return true;
        }
        if (pkg.equals(ownPackage) || pkg.equals(homePackage) || pkg.equals(imePackage)) {
            return true;
        }
        // Любой лаунчер (не только текущий HOME) — исключение: подмена/блокировка лаунчера
        // делает устройство неуправляемым (правило проекта, 2026-12-24).
        if (launcherPackages != null && launcherPackages.contains(pkg)) {
            return true;
        }
        return ALWAYS_ALLOWED.contains(pkg);
    }

    /**
     * Решение о блокировке foreground-приложения.
     *
     * @param pkg              пакет активного приложения
     * @param blockEnabled     включён ли запрет ({@code config.blockUnlistedApps})
     * @param deviceLocked     устройство заблокировано администратором ({@code config.lock})
     * @param allowedPackages  пакеты из конфигурации ({@link #allowedPackagesFrom})
     * @param ownPackage       свой пакет (лаунчер)
     * @param homePackage      текущий HOME-пакет
     * @param imePackage       текущая клавиатура
     * @param launcherPackages пакеты всех HOME-приложений устройства (исключения)
     * @return {@code true} — приложение нужно заблокировать (вернуть на лаунчер)
     */
    public static boolean shouldBlock(String pkg, boolean blockEnabled, boolean deviceLocked,
                                      Set<String> allowedPackages, String ownPackage,
                                      String homePackage, String imePackage, Set<String> launcherPackages) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        if (isAlwaysAllowed(pkg, ownPackage, homePackage, imePackage, launcherPackages)) {
            return false;
        }
        // Блокировка администратором: «залипаем» только на экран блокировки — блокируем всё прочее.
        if (deviceLocked) {
            return true;
        }
        if (!blockEnabled) {
            return false;
        }
        if (allowedPackages == null || allowedPackages.isEmpty()) {
            // Список пуст — «нечем запрещать»: устройство не должно оказаться заблокированным.
            return false;
        }
        return !allowedPackages.contains(pkg);
    }

    /**
     * Куда возвращать пользователя после блокировки «приложение вне списка»: на штатный лаунчер
     * устройства или в Qurity MDM?
     *
     * <p><b>Зачем отдельное решение (дефект 2026-12-24).</b> При включённом поле «Запускать с другим
     * лаунчером» ({@code runDefaultLauncher}) устройство работает со штатным лаунчером (например,
     * One UI), а Qurity MDM своим HOME-компонентом выступать НЕ должен. Прежнее поведение всегда
     * поднимало {@code MainActivity} — пользователь, открывший запрещённое приложение, попадал
     * в Qurity MDM, а не на системный рабочий стол.
     *
     * <p><b>Тихое сворачивание (запрос владельца, 2026-12-24).</b> Когда этот метод возвращает
     * {@code true}, блокировка приложения выполняется <b>без окна «Доступ запрещён»</b>: accessibility-сервис
     * просто выполняет системное действие HOME, и пользователь остаётся на штатном рабочем столе.
     * Окно QMDM имеет смысл только тогда, когда лаунчером является сам Qurity MDM; при работе со
     * штатным лаунчером лишний экран-сообщение не нужен — систему не подменяем.
     *
     * @param runDefaultLauncher значение {@code config.runDefaultLauncher} ({@code null} — поле не задано)
     * @param qmdmIsCurrentHome  является ли Qurity MDM текущим HOME — резерв на случай, когда
     *                           конфигурация ещё не загружена (тогда решение берётся по факту)
     * @return {@code true} — работаем со штатным лаунчером (тихое сворачивание без окна QMDM)
     */
    public static boolean shouldReturnToDefaultLauncher(Boolean runDefaultLauncher, boolean qmdmIsCurrentHome) {
        if (runDefaultLauncher != null) {
            return runDefaultLauncher;
        }
        return !qmdmIsCurrentHome;
    }

    /**
     * Разрешать ли возврат на «лаунчер по умолчанию» ({@code openDefaultLauncher}, интент
     * {@code ACTION_MAIN}/{@code CATEGORY_HOME}) после блокировки приложения вне списка.
     *
     * <p><b>Зачем отдельное решение (дефект 2026-12-29, киоск).</b> В режиме киоска лаунчером по
     * умолчанию является <b>сам Qurity MDM</b>. Безусловный {@code openDefaultLauncher()} тогда
     * запускает HOME самим собой: система перезапускает {@code MainActivity}, повторный
     * {@code onResume} снова уходит в тот же метод, активити закрывается ({@code finish()}) и
     * создаётся заново — <b>бесконечный цикл «HOME → launch → finish → HOME»</b>, и лаунчер
     * перестаёт отвечать. Возврат на «лаунчер по умолчанию» имеет смысл <b>только когда это не
     * мы сами</b>: чужое приложение уже свёрнуто системным {@code GLOBAL_ACTION_HOME}
     * (accessibility-сервис), и в киоске мы просто остаёмся на рабочем столе Qurity MDM.
     *
     * @param qmdmIsCurrentHome является ли Qurity MDM текущим HOME (лаунчером по умолчанию)
     * @return {@code true} — можно вызывать {@code openDefaultLauncher()};
     *         {@code false} — возврат запрещён (это был бы самоперезапуск → цикл)
     */
    public static boolean shouldOpenDefaultLauncher(boolean qmdmIsCurrentHome) {
        return !qmdmIsCurrentHome;
    }
}
