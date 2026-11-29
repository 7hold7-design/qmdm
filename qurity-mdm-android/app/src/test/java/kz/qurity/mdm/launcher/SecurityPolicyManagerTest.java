/**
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

import kz.qurity.mdm.launcher.helper.SecurityPolicyManager;

/**
 * Тесты решения об установке CA-сертификата (G9).
 *
 * <p><b>Почему это важнее «счастливого пути».</b> Применение политик идёт на <b>каждой</b>
 * синхронизации конфигурации («Configuration updated» → {@code applyAndReport}). Если решение
 * об установке ошибётся в сторону «ставить всегда», сертификат будет переустанавливаться при
 * каждом обновлении конфигурации: лишние обращения к {@code system_server} и перезапись записи
 * в хранилище доверенных CA без всякого эффекта. Если ошибётся в другую сторону — доверие
 * сертификату не будет установлено вовсе. Тесты фиксируют оба инварианта.
 */
public class SecurityPolicyManagerTest {

    @Test
    public void installsWhenHashMatchesAndNotTrusted() {
        // Обычный случай: сертификат новый и целостность подтверждена — установить.
        assertTrue(SecurityPolicyManager.shouldInstallCa(true, false));
    }

    @Test
    public void skipsWhenAlreadyTrustedOnDevice() {
        // Главный инвариант дефекта: уже доверенный сертификат не переустанавливается,
        // иначе каждая синхронизация конфигурации «трогала» бы хранилище доверенных CA.
        assertFalse(SecurityPolicyManager.shouldInstallCa(true, true));
    }

    @Test
    public void skipsWhenHashMismatch() {
        // Хеш не совпал (подмена в канале/битый PEM): устанавливать нельзя, даже если
        // сертификата на устройстве нет — иначе доверие получил бы чужой сертификат.
        assertFalse(SecurityPolicyManager.shouldInstallCa(false, false));
        assertFalse(SecurityPolicyManager.shouldInstallCa(false, true));
    }
}
