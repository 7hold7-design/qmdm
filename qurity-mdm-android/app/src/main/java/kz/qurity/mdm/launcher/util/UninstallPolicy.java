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

/**
 * Чистая политика «удалить приложения вне списка конфигурации» (V65).
 *
 * <p><b>Зачем отдельный класс.</b> Решение принимает {@code helper/ConfigUpdater} (через
 * {@code InstallUtils.silentUninstallApplication}). Ошибка здесь означает либо «стороннее
 * приложение осталось на устройстве», либо — что опаснее — удаление критичного для работы
 * устройства пакета (HOME-лаунчер, клавиатура, SystemUI), после которого устройство становится
 * неуправляемым. Поэтому логика вынесена из Android-кода и покрыта обычным JVM-тестом
 * (паттерн {@link AppLaunchPolicy}, {@link AppHidePolicy}, {@link FileAccessPolicy}).
 *
 * <p><b>Три инварианта (без них «кирпич» или потеря нужного ПО).</b>
 * <ol>
 *   <li><b>флаг выключен → пусто</b>: политика действует только при явном включении;</li>
 *   <li><b>список приложений конфигурации пуст → пусто</b>: «нечем запрещать» — иначе устройство
 *       без настроенного списка лишилось бы всего установленного;</li>
 *   <li><b>критичные и системные пакеты не удаляются никогда</b>: свой пакет, HOME-лаунчеры,
 *       текущая клавиатура, системный минимум ({@link AppLaunchPolicy#isAlwaysAllowed}) и любые
 *       <b>системные</b> приложения ({@code FLAG_SYSTEM}) — их удаление необратимо и не
 *       восстанавливается MDM.</li>
 * </ol>
 *
 * <p><b>Область действия.</b> Удаляются только <b>сторонние</b> (не-системные) приложения,
 * установленные вручную вне списка конфигурации. Системные приложения, убранные из конфигурации,
 * при этом остаются на устройстве (как и при удалении из конфигурации, ADR-023) — их «удаление»
 * на практике было бы скрытием или приостановом, а для этого есть отдельные политики.
 */
public final class UninstallPolicy {

    private UninstallPolicy() {
        // утилитный класс
    }

    /**
     * Одно установленное приложение: пакет и признак «системное».
     *
     * <p>Отдельный immutable-носитель нужен, чтобы политика оставалась чистой (без
     * {@code android.content.pm.PackageManager}) и покрывалась обычным JVM-тестом.
     */
    public static final class Installed {
        private final String pkg;
        private final boolean system;

        public Installed(String pkg, boolean system) {
            this.pkg = pkg;
            this.system = system;
        }

        public String getPkg() {
            return pkg;
        }

        public boolean isSystem() {
            return system;
        }
    }

    /**
     * Вычисляет пакеты, которые нужно удалить с устройства.
     *
     * @param installed           установленные приложения (пакет + признак «системное»); {@code null} → пусто
     * @param allowed             пакеты, разрешённые конфигурацией ({@link AppLaunchPolicy#allowedPackagesFrom});
     *                            {@code null}/пусто → «нечем запрещать» → пусто
     * @param enabled             включён ли флаг {@code uninstallUnlistedApps}
     * @param ownPackage          свой пакет (лаунчер)
     * @param homePackage         текущий HOME-пакет
     * @param imePackage          текущая клавиатура
     * @param launcherPackages    пакеты всех HOME-приложений устройства (исключения); может быть {@code null}
     * @return набор пакетов к удалению (порядок сохранён, без дублей); пустой — удалять нечего
     */
    public static Set<String> undesiredInstalled(List<Installed> installed, Set<String> allowed,
                                                 boolean enabled, String ownPackage, String homePackage,
                                                 String imePackage, Set<String> launcherPackages) {
        Set<String> result = new LinkedHashSet<>();
        if (!enabled || installed == null || installed.isEmpty()) {
            return result;
        }
        if (allowed == null || allowed.isEmpty()) {
            // Список конфигурации пуст — «нечем запрещать»: устройство не должно остаться без ПО.
            return result;
        }
        for (Installed app : installed) {
            if (app == null) {
                continue;
            }
            String pkg = app.getPkg();
            if (pkg == null || pkg.trim().isEmpty()) {
                continue;
            }
            pkg = pkg.trim();
            if (app.isSystem()) {
                // Системные приложения не удаляем: необратимо и не восстанавливается MDM.
                continue;
            }
            if (AppLaunchPolicy.isAlwaysAllowed(pkg, ownPackage, homePackage, imePackage, launcherPackages)) {
                // Критичный пакет (свой, HOME, лаунчеры, клавиатура, SystemUI/GSF/Настройки/…).
                continue;
            }
            if (allowed.contains(pkg)) {
                // Разрешён конфигурацией — оставляем.
                continue;
            }
            result.add(pkg);
        }
        return result;
    }
}
