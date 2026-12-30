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

import java.util.List;

import kz.qurity.mdm.launcher.json.Application;

/**
 * Чистая политика «расхождение состава приложений конфигурации» (2026-12-29).
 *
 * <p><b>Зачем отдельный класс.</b> Дефект (устройство {@code RF8NA0A7SPB}, Android 10):
 * администратор <b>удалил приложение на телефоне</b> и ждал, что конфигурация его вернёт.
 * Конфигурация на сервере была верной (приложение с URL), но клиент перечитывает её
 * <b>только</b> по push {@code configUpdated} (приходит лишь когда конфигурацию
 * <i>сохранили</i> в панели) либо по <b>6-часовому</b> страховочному таймеру
 * ({@code PushNotificationWorker.CONFIG_UPDATE_INTERVAL}). Удаление приложения на
 * устройстве не запускает сверку, поэтому «пропавшее» приложение не возвращалось часами.
 *
 * <p>Решение «пора ли принудительно перечитать и применить конфигурацию, потому что
 * приложение из списка отсутствует» вынесено из Android-кода в чистую функцию и покрыто
 * обычным JVM-тестом (паттерн {@link UninstallPolicy}, {@link AppLaunchPolicy}).
 *
 * <p><b>Что считается расхождением.</b> Приложение из конфигурации <b>с URL</b> (иначе это
 * системное/неустанавливаемое — см. {@code InstallUtils.generateApplicationsForInstallList},
 * строка «An app without URL is a system app»), ссылка <b>установить</b>
 * ({@code !remove}), тип {@code app} (не web/intent) — и которого <b>нет</b> на устройстве.
 * Версии здесь не сравниваются: обновления по расписанию — отдельный сценарий, а здесь важно
 * именно возвращение <b>отсутствующего</b> приложения.
 */
public final class AppInstallDriftPolicy {

    private AppInstallDriftPolicy() {
        // утилитный класс
    }

    /**
     * Пора ли принудительно обновить конфигурацию из-за отсутствующего приложения.
     *
     * @param applications приложения из конфигурации (может быть {@code null} или пустым —
     *                     тогда расхождения нет: сверять не с чем)
     * @param installed    проверка «установлен ли пакет»; обычно
     *                     {@code pkg -> packageManager.getPackageInfo(pkg, 0) != NameNotFound}
     * @return {@code true}, если хотя бы одно установочное приложение отсутствует на устройстве
     */
    public static boolean missingConfigApp(List<Application> applications, PackageChecker installed) {
        if (applications == null || applications.isEmpty() || installed == null) {
            return false;
        }
        for (Application a : applications) {
            if (a == null) {
                continue;
            }
            // Только «настоящие» приложения: web-ссылки и intent-ярлыки не устанавливаются.
            String type = a.getType();
            if (type != null && !Application.TYPE_APP.equals(type)) {
                continue;
            }
            // Приложения «на удаление» не устанавливаем — их отсутствие это норма.
            if (a.isRemove()) {
                continue;
            }
            // Без URL устанавливать нечего (системное приложение, уже присутствующее).
            String url = a.getUrl();
            if (url == null || url.trim().isEmpty()) {
                continue;
            }
            String pkg = a.getPkg();
            if (pkg == null || pkg.trim().isEmpty()) {
                continue;
            }
            if (!installed.isInstalled(pkg)) {
                return true;
            }
        }
        return false;
    }

    /** Проверка «пакет установлен» (отделена от Android для тестируемости политики). */
    public interface PackageChecker {
        boolean isInstalled(String packageName);
    }
}
