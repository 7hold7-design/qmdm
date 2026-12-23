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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import kz.qurity.mdm.launcher.util.AccessibilityServiceHelper;

/**
 * Тесты работы со списком accessibility-сервисов (B3).
 *
 * <p><b>Почему это важнее «счастливого пути».</b> Значение настройки
 * {@code ENABLED_ACCESSIBILITY_SERVICES} — общий системный список: в нём живут
 * сервисы вендора, сервисы доступности для людей с ограниченными возможностями и
 * сервис самого MDM. Ошибка «перезаписать» (а не дополнить) тихо ломает чужие
 * функции и лишает пользователя средств доступности. Эти тесты фиксируют
 * инвариант: <b>ничего лишнего не теряется и не добавляется</b>.
 */
public class AccessibilityServiceHelperTest {

    private static final String OURS =
            "kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.pro.service"
                    + ".CheckForegroundAppAccessibilityService";
    private static final String APUPPET = "kz.qurity.mdm.control/kz.qurity.mdm.control.GestureDispatchService";
    private static final String TALKBACK = "com.google.android.marvin.talkback/.TalkBackService";
    private static final String WINDOW_FLAG = "0";

    @Test
    public void addComponentKeepsOtherServices() {
        // Главный инвариант: включение своего сервиса не должно снести чужой.
        String result = AccessibilityServiceHelper.addComponent(APUPPET, OURS);
        assertEquals(APUPPET + ":" + OURS, result);
    }

    @Test
    public void addComponentKeepsServiceFlags() {
        // Флаг чужого сервиса — часть его конфигурации; потеря флага меняет поведение.
        String result = AccessibilityServiceHelper.addComponent(TALKBACK + ":" + WINDOW_FLAG, OURS);
        assertEquals(TALKBACK + ":" + WINDOW_FLAG + ":" + OURS, result);
    }

    @Test
    public void addComponentIsIdempotent() {
        // Повторный вызов не должен добавлять дубль: иначе список рос бы бесконечно,
        // а каждая синхронизация конфигурации правила бы настройку.
        String once = AccessibilityServiceHelper.addComponent(null, OURS);
        String twice = AccessibilityServiceHelper.addComponent(once, OURS);
        assertEquals(once, twice);
        assertEquals(OURS, once);
    }

    @Test
    public void addComponentToEmptyValue() {
        assertEquals(OURS, AccessibilityServiceHelper.addComponent(null, OURS));
        assertEquals(OURS, AccessibilityServiceHelper.addComponent("", OURS));
        assertEquals(OURS, AccessibilityServiceHelper.addComponent("   ", OURS));
    }

    @Test
    public void addComponentToleratesMessyValue() {
        // Пустые токены и лишние разделители приходят из живых устройств: «::» — не редкость.
        String result = AccessibilityServiceHelper.addComponent(":" + APUPPET + "::", OURS);
        assertEquals(APUPPET + ":" + OURS, result);
    }

    @Test
    public void removeComponentDropsOnlyOwnService() {
        String result = AccessibilityServiceHelper.removeComponent(APUPPET + ":" + OURS, OURS);
        assertEquals(APUPPET, result);
    }

    @Test
    public void removeComponentDropsOwnFlagToo() {
        // Флаг, оставшийся после удаления своего сервиса, «прилип» бы к следующему
        // компоненту — то есть изменил бы настройки чужого сервиса.
        String value = OURS + ":" + WINDOW_FLAG + ":" + APUPPET;
        assertEquals(APUPPET, AccessibilityServiceHelper.removeComponent(value, OURS));
    }

    @Test
    public void removeComponentKeepsOthersFlags() {
        String value = TALKBACK + ":" + WINDOW_FLAG + ":" + OURS;
        assertEquals(TALKBACK + ":" + WINDOW_FLAG,
                AccessibilityServiceHelper.removeComponent(value, OURS));
    }

    @Test
    public void componentsOfIgnoresFlags() {
        // Флаг («0») — не компонент: спутать их значит «найти» сервис, которого нет.
        assertEquals(Arrays.asList(APUPPET, OURS),
                AccessibilityServiceHelper.componentsOf(APUPPET + ":" + OURS + ":" + WINDOW_FLAG));
        assertEquals(Collections.<String>emptyList(),
                AccessibilityServiceHelper.componentsOf(WINDOW_FLAG));
        assertEquals(Collections.<String>emptyList(),
                AccessibilityServiceHelper.componentsOf(null));
    }

    @Test
    public void isComponentTokenRequiresSlash() {
        assertTrue(AccessibilityServiceHelper.isComponentToken(OURS));
        assertTrue(AccessibilityServiceHelper.isComponentToken(APUPPET));
        assertFalse(AccessibilityServiceHelper.isComponentToken(WINDOW_FLAG));
        assertFalse(AccessibilityServiceHelper.isComponentToken(""));
        assertFalse(AccessibilityServiceHelper.isComponentToken(null));
    }

    @Test
    public void normalizeRemovesEmptyTokens() {
        assertEquals(APUPPET + ":" + OURS,
                AccessibilityServiceHelper.normalize(":" + APUPPET + "::" + OURS + ":"));
        assertEquals("", AccessibilityServiceHelper.normalize(null));
        assertEquals("", AccessibilityServiceHelper.normalize("::"));
    }

    @Test
    public void ownServiceClassNameMatchesManifestDeclaration() {
        // Класс сервиса обязан совпадать с <service> в манифесте, иначе настройка укажет
        // в никуда, и система молча проигнорирует включение («включено, но не работает»).
        assertEquals("kz.qurity.mdm.launcher.pro.service.CheckForegroundAppAccessibilityService",
                Const.ACCESSIBILITY_SERVICE_CLASS_NAME);
        // Полное имя, а не сокращение: сокращение (".pro.service.X") в настройке недопустимо.
        assertFalse(Const.ACCESSIBILITY_SERVICE_CLASS_NAME.startsWith("."));
        // Класс, а не компонент: разделитель "/" добавляет AccessibilityServiceHelper
        // (имя пакета берётся из Context).
        assertFalse(Const.ACCESSIBILITY_SERVICE_CLASS_NAME.contains("/"));
    }

    @Test
    public void accessibilityFlagConstantsMatchSecureSettingsContract() {
        // Значение ACCESSIBILITY_ENABLED в Settings.Secure — 0/1; иная константа молча
        // означала бы «функция выключена» и включение никогда бы не подтвердилось.
        assertEquals(1, Const.ACCESSIBILITY_FLAG_ENABLED);
        assertEquals(0, Const.ACCESSIBILITY_FLAG_DISABLED);
    }

    // ---------------------------------------------------------------------------------------
    // Список разрешённых сторонних сервисов (setPermittedAccessibilityServices)
    // ---------------------------------------------------------------------------------------

    private static final String OWN_PACKAGE = "kz.qurity.mdm.launcher";
    private static final String TALKBACK_PACKAGE = "com.google.android.marvin.talkback";
    private static final String CONTROL_PACKAGE = "kz.qurity.mdm.control";

    @Test
    public void permittedAllowlistAddsOwnPackageAndKeepsCurrentOnes() {
        // Список существующих разрешений не переписывается: снятие чужого разрешения
        // «заодно» отключило бы уже работающий у клиента сервис.
        List<String> result = AccessibilityServiceHelper.permittedAllowlist(
                Collections.singletonList(TALKBACK_PACKAGE),
                Collections.<String>emptyList(), OWN_PACKAGE);
        assertEquals(Arrays.asList(TALKBACK_PACKAGE, OWN_PACKAGE), result);
    }

    @Test
    public void permittedAllowlistKeepsAlreadyEnabledServices() {
        // Требование платформы: в списке обязаны быть ВСЕ уже включённые сторонние сервисы,
        // иначе setPermittedAccessibilityServices вернёт false и ничего не применит.
        List<String> result = AccessibilityServiceHelper.permittedAllowlist(
                Collections.<String>emptyList(),
                Arrays.asList(TALKBACK, WINDOW_FLAG, APUPPET),
                OWN_PACKAGE);
        assertEquals(Arrays.asList(OWN_PACKAGE, TALKBACK_PACKAGE, CONTROL_PACKAGE), result);
    }

    @Test
    public void permittedAllowlistIsIdempotent() {
        // Повторный вызов (каждая синхронизация конфигурации) не должен менять список:
        // иначе настройку политики правило бы «на каждой синхронизации».
        List<String> result = AccessibilityServiceHelper.permittedAllowlist(
                Arrays.asList(OWN_PACKAGE, CONTROL_PACKAGE),
                Collections.singletonList(APUPPET), OWN_PACKAGE);
        assertEquals(Arrays.asList(OWN_PACKAGE, CONTROL_PACKAGE), result);
    }

    @Test
    public void permittedAllowlistHandlesNullInputs() {
        // null-список означает «не ограничен» (вызывающий в этом случае платформу не трогает);
        // функция всё равно не должна падать.
        assertEquals(Collections.singletonList(OWN_PACKAGE),
                AccessibilityServiceHelper.permittedAllowlist(null, null, OWN_PACKAGE));
    }

    @Test
    public void permittedAllowlistIgnoresGarbageTokens() {
        // «Мусорные» токены приходят из живых значений настроек; невалидное имя в списке
        // разрешённых бессмысленно, а «пустое имя» вообще опасно (платформа получила бы хлам).
        List<String> result = AccessibilityServiceHelper.permittedAllowlist(
                Arrays.asList("", "   ", WINDOW_FLAG, "pkg/", "no-dot", ":bad"),
                Arrays.asList(WINDOW_FLAG, null, "broken/class"),
                OWN_PACKAGE);
        assertEquals(Collections.singletonList(OWN_PACKAGE), result);
    }

    @Test
    public void isPackageTokenRejectsFlagsAndComponents() {
        assertTrue(AccessibilityServiceHelper.isPackageToken(OWN_PACKAGE));
        assertTrue(AccessibilityServiceHelper.isPackageToken(CONTROL_PACKAGE));
        assertFalse(AccessibilityServiceHelper.isPackageToken(WINDOW_FLAG));
        assertFalse(AccessibilityServiceHelper.isPackageToken(OURS));
        assertFalse(AccessibilityServiceHelper.isPackageToken("no-dot"));
        assertFalse(AccessibilityServiceHelper.isPackageToken(""));
        assertFalse(AccessibilityServiceHelper.isPackageToken(null));
    }
}
