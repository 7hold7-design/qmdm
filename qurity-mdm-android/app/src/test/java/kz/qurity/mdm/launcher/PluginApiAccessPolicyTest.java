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

package kz.qurity.mdm.launcher;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import kz.qurity.mdm.launcher.util.PluginApiAccessPolicy;

/**
 * Тесты политики доступа к AIDL-API плагинов (техдолг №30).
 *
 * <p><b>Почему это важнее «счастливого пути».</b> {@code PluginApiService} —
 * экспортированный компонент, доступный любому приложению на устройстве. Его методы
 * действуют «от имени» пакета, который передан аргументом. Если проверка ошибётся
 * в сторону «разрешить», одно приложение сможет записать настройки за другое
 * (подменить прокси-URL, например) или приписать ему логи. Эти тесты фиксируют
 * инвариант: распоряжаться можно только теми пакетами, которыми владеет
 * UID вызывающего.
 *
 * <p><b>Второй по важности инвариант — совместимость.</b> На парке потребители
 * подписаны другими сертификатами и передают свой {@code context.getPackageName()},
 * поэтому легитимный вызов обязан проходить без изменений: иначе проверка
 * «починит» безопасность ценой остановки всего парка.
 */
public class PluginApiAccessPolicyTest {

    private static final int OWN_UID = 10050;
    private static final int CALLER_UID = 10123;

    @Test
    public void allowsCallerToActForItsOwnPackage() {
        // Штатный случай: плагин передаёт context.getPackageName().
        assertTrue(PluginApiAccessPolicy.canActForPackage(
                CALLER_UID, OWN_UID, "kz.qurity.shumomer", true));
    }

    @Test
    public void rejectsCallerActingForForeignPackage() {
        // Главная угроза: приложение пишет настройки «за другое приложение».
        assertFalse(PluginApiAccessPolicy.canActForPackage(
                CALLER_UID, OWN_UID, "kz.qurity.mdm.launcher", false));
        assertFalse(PluginApiAccessPolicy.canActForPackage(
                CALLER_UID, OWN_UID, "com.bank.app", false));
    }

    @Test
    public void allowsOwnProcessCalls() {
        // Вызов из нашего же процесса — не Binder-транзакция чужого приложения.
        assertTrue(PluginApiAccessPolicy.canActForPackage(
                OWN_UID, OWN_UID, "kz.qurity.mdm.launcher", false));
        assertTrue(PluginApiAccessPolicy.canActForPackage(
                OWN_UID, OWN_UID, "любой.пакет", false));
    }

    @Test
    public void rejectsEmptyOrNullPackageId() {
        // Без packageId нельзя проверить владельца, а ключ настройки строится
        // как packageId + "." + attr — пустая основа смешала бы настройки.
        assertFalse(PluginApiAccessPolicy.canActForPackage(CALLER_UID, OWN_UID, null, true));
        assertFalse(PluginApiAccessPolicy.canActForPackage(CALLER_UID, OWN_UID, "", true));
        assertFalse(PluginApiAccessPolicy.canActForPackage(CALLER_UID, OWN_UID, "   ", true));
    }

    @Test
    public void ownsPackageAcceptsAnyPackageOfTheUid() {
        // sharedUserId: у одного UID может быть несколько пакетов.
        final String[] packages = {"kz.qurity.plugin.a", "kz.qurity.plugin.b"};
        assertTrue(PluginApiAccessPolicy.ownsPackage(packages, "kz.qurity.plugin.a"));
        assertTrue(PluginApiAccessPolicy.ownsPackage(packages, "kz.qurity.plugin.b"));
        assertFalse(PluginApiAccessPolicy.ownsPackage(packages, "kz.qurity.plugin.c"));
    }

    @Test
    public void ownsPackageIsSafeOnMissingData() {
        // Неизвестный UID: getPackagesForUid() возвращает null — не падать, а запретить.
        assertFalse(PluginApiAccessPolicy.ownsPackage(null, "kz.qurity.mdm.launcher"));
        assertFalse(PluginApiAccessPolicy.ownsPackage(new String[]{null}, "kz.qurity.mdm.launcher"));
        assertFalse(PluginApiAccessPolicy.ownsPackage(new String[]{"a"}, null));
    }

    @Test
    public void queryConfigAllowedForOwnProcessOnly() {
        // Техдолг №33: queryConfig() без ключа закрыт для сторонних приложений.
        // Доступен только своему процессу (включая приложения с тем же sharedUserId).
        assertTrue(PluginApiAccessPolicy.canCallQueryConfig(OWN_UID, OWN_UID));
    }

    @Test
    public void queryConfigRejectedForForeignProcess() {
        // Внешний процесс конфигурацию не получает: привилегированного AIDL-пути
        // больше нет (ADR-031), конфигурация доступна только процессу лаунчера.
        assertFalse(PluginApiAccessPolicy.canCallQueryConfig(CALLER_UID, OWN_UID));
        assertFalse(PluginApiAccessPolicy.canCallQueryConfig(0, OWN_UID));   // system uid
        assertFalse(PluginApiAccessPolicy.canCallQueryConfig(1000, OWN_UID)); // system
    }

    @Test
    public void isCaseSensitive() {
        // Имена пакетов в Android регистрозависимы: «похожее» имя — не своё.
        assertFalse(PluginApiAccessPolicy.ownsPackage(
                new String[]{"kz.qurity.mdm.launcher"}, "kz.qurity.mdm.Launcher"));
        assertFalse(PluginApiAccessPolicy.ownsPackage(
                new String[]{"kz.qurity.plugin"}, "kz.qurity.plugin "));
    }

    @Test
    public void rejectsPrefixLookAlikePackage() {
        // Пакет-«двойник» с общим префиксом не должен проходить.
        assertFalse(PluginApiAccessPolicy.ownsPackage(
                new String[]{"kz.qurity.mdm"}, "kz.qurity.mdm.evil"));
    }
}
