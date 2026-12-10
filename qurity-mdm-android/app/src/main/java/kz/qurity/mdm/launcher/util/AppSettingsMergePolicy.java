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

import kz.qurity.mdm.launcher.json.ApplicationSetting;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Политика «эффективных» настроек приложений при синхронизации конфигурации
 * (техдолг №45.2, вариант C: сервер — источник истины, но свежее значение устройства не теряется).
 *
 * <p><b>Зачем.</b> Карта настроек пересобиралась из серверного {@code ServerConfig} целиком
 * ({@code clear()} + {@code put()}), поэтому значение, выставленное приложением через
 * {@code MDMService.Preferences.set(...)}, жило до первой синхронизации. Теперь оно сохраняется,
 * если оно <b>новее</b> серверного и настройка <b>не</b> помечена «только чтение».
 *
 * <p><b>Границы (важно):</b>
 * <ul>
 *   <li>состав настроек задаёт <b>конфигурация</b>: записи, существующие только на устройстве
 *       (созданные в обход конфигурации), при синхронизации <b>не сохраняются</b> — их значения
 *       видны в отчёте устройства, а в конфигурацию их переносит администратор явным действием в панели;</li>
 *   <li>флаг {@code readOnly} всегда берётся <b>с сервера</b> — политика не предмет торга с устройством
 *       (для таких настроек {@code setAppPreference} и так возвращает {@code false});</li>
 *   <li>серверные объекты <b>не мутируются</b> — возвращаются копии (иначе правка карты меняла бы
 *       загруженную конфигурацию).</li>
 * </ul>
 *
 * <p>Логика чистая (без Android API) — покрыта JVM-тестом {@code AppSettingsMergePolicyTest}.
 */
public final class AppSettingsMergePolicy {

    private AppSettingsMergePolicy() {
    }

    /**
     * Строит эффективную карту настроек: базой идут записи конфигурации, значение устройства
     * замещает серверное, если оно новее и настройка не «только чтение».
     *
     * @param fromServer настройки из {@code ServerConfig} (состав — источник истины)
     * @param local      текущая карта устройства (может быть {@code null})
     * @return новая карта записей-копий, ключ — {@code <packageId>.<имя>}
     */
    public static Map<String, ApplicationSetting> merge(
            List<ApplicationSetting> fromServer, Map<String, ApplicationSetting> local) {

        Map<String, ApplicationSetting> effective = new LinkedHashMap<>();
        if (fromServer == null) {
            return effective;
        }
        for (ApplicationSetting serverSetting : fromServer) {
            if (serverSetting == null
                    || serverSetting.getPackageId() == null
                    || serverSetting.getName() == null) {
                continue;
            }
            String key = keyOf(serverSetting);
            ApplicationSetting effectiveSetting = copy(serverSetting);

            ApplicationSetting localSetting = local == null ? null : local.get(key);
            if (localSetting != null
                    && !serverSetting.isReadOnly()
                    && localSetting.getLastUpdate() > serverSetting.getLastUpdate()) {
                effectiveSetting.setValue(localSetting.getValue());
                effectiveSetting.setLastUpdate(localSetting.getLastUpdate());
            }
            effective.put(key, effectiveSetting);
        }
        return effective;
    }

    /** Ключ настройки: {@code <packageId>.<имя>} (совпадает с форматом панели и сервера). */
    public static String keyOf(ApplicationSetting setting) {
        return setting.getPackageId() + "." + setting.getName();
    }

    private static ApplicationSetting copy(ApplicationSetting source) {
        ApplicationSetting copy = new ApplicationSetting();
        copy.setPackageId(source.getPackageId());
        copy.setName(source.getName());
        copy.setType(source.getType());
        copy.setValue(source.getValue());
        copy.setReadOnly(source.isReadOnly());
        copy.setLastUpdate(source.getLastUpdate());
        return copy;
    }
}
