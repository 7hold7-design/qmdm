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
 * Чистая логика экрана блокировки (без Android-зависимостей) — тестируется в JVM.
 *
 * <p>Здесь живёт единственное правило, которое легко нарушить незаметно: экран блокировки
 * на время своей работы включает общесистемное ограничение
 * {@code UserManager.DISALLOW_CREATE_WINDOWS} (запрет сторонним приложениям создавать окна
 * поверх). При разблокировке его нужно снять — <b>но только если оно не задано
 * конфигурацией устройства</b> ({@code configurations.restrictions}), иначе мы молча
 * отменили бы политику администратора.
 */
public final class LockScreenPolicy {

    private LockScreenPolicy() {
    }

    /**
     * Содержит ли список ограничений конфигурации указанное ограничение.
     *
     * <p>Формат списка — CSV (как его применяет {@code Utils.lockUserRestrictions}):
     * {@code "no_install_apps, no_uninstall_apps"}. Регистр имён значим (это имена
     * констант {@code UserManager}), но пробелы вокруг элементов допускаются.
     *
     * @param restrictionsCsv список из конфигурации (может быть {@code null}/пустым)
     * @param restriction     имя ограничения, например {@code "no_create_windows"}
     */
    public static boolean isRestrictionRequired(String restrictionsCsv, String restriction) {
        if (restrictionsCsv == null || restriction == null) {
            return false;
        }
        String[] parts = restrictionsCsv.split(",");
        for (String part : parts) {
            if (restriction.equals(part.trim())) {
                return true;
            }
        }
        return false;
    }
}
