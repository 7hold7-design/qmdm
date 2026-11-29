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

package kz.qurity.mdm.launcher.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты политики клиента удалённого управления (G10).
 *
 * <p><b>Почему эти тесты важнее «счастливого пути».</b>
 * <ul>
 *   <li><b>Пейсинг.</b> Без него клиент получил бы ~10 % кадров (замер: 1 из 10 без паузы) —
 *       при этом статическая проверка кода этого не видит.</li>
 *   <li><b>Право на ввод.</b> Инъекция может нажать любую кнопку в UI устройства, включая
 *       необратимые действия, поэтому она должна требовать <i>обоих</i> условий.</li>
 *   <li><b>Координаты.</b> Значение вне 0..1 означает жест «мимо» или подделку.</li>
 * </ul>
 */
public class RemoteControlPolicyTest {

    // ================= Пейсинг =================

    @Test
    public void frameIntervalForThreeFpsIsAtLeastMeasuredMinimum() {
        long interval = RemoteControlPolicy.frameIntervalMs(3);
        // 1000/3 = 333 мс — выше измеренного предела 300 мс, поэтому берётся именно оно.
        assertEquals(333L, interval);
        assertTrue("Пауза не может быть меньше измеренного предела платформы",
                interval >= RemoteControlPolicy.MIN_FRAME_INTERVAL_MS);
    }

    @Test
    public void frameIntervalNeverDropsBelowMeasuredLimitEvenForHighFps() {
        // Сервер может прислать 10 fps (старая версия/ошибка) — клиент обязан не выйти
        // за пределы платформы, иначе получит поток отказов errorCode=3.
        long interval = RemoteControlPolicy.frameIntervalMs(10);
        // Проверяем ИНВАРИАНТ (пауза не меньше измеренного предела), а не точное значение:
        // кламп fps до 3 даёт 333 мс — это строго безопаснее предела 300 мс.
        assertTrue("Пауза обязана быть не меньше измеренного предела платформы",
                interval >= RemoteControlPolicy.MIN_FRAME_INTERVAL_MS);
        assertEquals(333L, interval);
    }

    @Test
    public void frameIntervalHandlesDegenerateFps() {
        // Ноль/отрицательное значение не должно приводить к делению на ноль.
        // Кламп до MIN_FPS=1 даёт самую редкую (и самую безопасную) частоту.
        long zero = RemoteControlPolicy.frameIntervalMs(0);
        long negative = RemoteControlPolicy.frameIntervalMs(-5);
        assertTrue(zero >= RemoteControlPolicy.MIN_FRAME_INTERVAL_MS);
        assertTrue(negative >= RemoteControlPolicy.MIN_FRAME_INTERVAL_MS);
        assertEquals(1000L, zero);      // 1 fps — «безопасное» поведение на битом вводе
        assertEquals(1000L, negative);
    }

    @Test
    public void frameIntervalForOneFpsIsOneSecond() {
        assertEquals(1000L, RemoteControlPolicy.frameIntervalMs(1));
    }

    // ================= Параметры сессии =================

    @Test
    public void sanitizeKeepsReasonableServerValues() {
        RemoteControlPolicy.SessionParams params = RemoteControlPolicy.sanitize(3, 854, 854);
        assertEquals(3, params.getFps());
        assertEquals(854, params.getMaxWidth());
        assertEquals(854, params.getMaxLongSide());
    }

    @Test
    public void sanitizeClampsExcessiveServerValues() {
        // Сервер и клиент обновляются не одновременно — клиент обязан не выйти за пределы.
        RemoteControlPolicy.SessionParams params = RemoteControlPolicy.sanitize(30, 4000, 4000);
        assertEquals(RemoteControlPolicy.MAX_FPS, params.getFps());
        assertEquals(RemoteControlPolicy.MAX_FRAME_WIDTH, params.getMaxWidth());
        assertEquals(RemoteControlPolicy.MAX_FRAME_LONG_SIDE, params.getMaxLongSide());
    }

    @Test
    public void sanitizeClampsTooSmallValues() {
        RemoteControlPolicy.SessionParams params = RemoteControlPolicy.sanitize(0, 0, 0);
        assertEquals(RemoteControlPolicy.MIN_FPS, params.getFps());
        assertEquals(RemoteControlPolicy.MIN_FRAME_WIDTH, params.getMaxWidth());
        assertEquals(RemoteControlPolicy.MIN_FRAME_LONG_SIDE, params.getMaxLongSide());
    }

    @Test
    public void sanitizeFallsBackToWidthWhenLongSideMissing() {
        // Сервер старой версии не присылает maxLongSide (0). Клиент обязан взять ширину:
        // иначе «0» означал бы безлимитный кадр и вернул бы дефект №38.
        RemoteControlPolicy.SessionParams params = RemoteControlPolicy.sanitize(3, 854, 0);
        assertEquals(854, params.getMaxLongSide());
    }

    @Test
    public void sessionParamsExposeInterval() {
        RemoteControlPolicy.SessionParams params = RemoteControlPolicy.sanitize(3, 854, 854);
        assertEquals(333L, params.frameIntervalMs());
    }

    // ================= Поддержка платформы =================

    @Test
    public void supportedOnlyFromApi30() {
        assertFalse(RemoteControlPolicy.isSupported(29));
        assertTrue(RemoteControlPolicy.isSupported(30));
        assertTrue(RemoteControlPolicy.isSupported(31));
        assertTrue(RemoteControlPolicy.isSupported(34));
    }

    // ================= Право на ввод =================

    @Test
    public void inputRequiresBothPermissionAndActiveSession() {
        assertTrue(RemoteControlPolicy.shouldPerformInput(true, true));
        // Право есть, но сессия закрыта — ввод выполнять нельзя: иначе «последний жест»
        // попадёт по интерфейсу уже после остановки.
        assertFalse(RemoteControlPolicy.shouldPerformInput(true, false));
        // Сессия идёт, но права нет (оператор смотрит) — ввод запрещён.
        assertFalse(RemoteControlPolicy.shouldPerformInput(false, true));
        assertFalse(RemoteControlPolicy.shouldPerformInput(false, false));
    }

    // ================= Координаты =================

    @Test
    public void coordinatesInsideUnitRangeAreValid() {
        assertTrue(RemoteControlPolicy.areCoordinatesValid(0f, 0f));
        assertTrue(RemoteControlPolicy.areCoordinatesValid(0.5f, 0.75f));
        assertTrue(RemoteControlPolicy.areCoordinatesValid(1f, 1f));
    }

    @Test
    public void coordinatesOutsideUnitRangeAreRejected() {
        assertFalse(RemoteControlPolicy.areCoordinatesValid(-0.01f, 0.5f));
        assertFalse(RemoteControlPolicy.areCoordinatesValid(0.5f, 1.01f));
        assertFalse(RemoteControlPolicy.areCoordinatesValid(Float.NaN, 0.5f));
    }

    @Test
    public void toPixelsScalesToScreen() {
        assertEquals(540f, RemoteControlPolicy.toPixels(0.5f, 1080), 0.01f);
        assertEquals(1200f, RemoteControlPolicy.toPixels(0.5f, 2400), 0.01f);
    }

    @Test
    public void toPixelsRejectsInvalidInput() {
        assertEquals(-1f, RemoteControlPolicy.toPixels(1.5f, 1080), 0.01f);
        assertEquals(-1f, RemoteControlPolicy.toPixels(0.5f, 0), 0.01f);
    }

    // ================= TTL =================

    @Test
    public void sessionExpiresAtDeadline() {
        assertFalse(RemoteControlPolicy.isExpired(1000L, 2000L));
        assertTrue(RemoteControlPolicy.isExpired(2000L, 2000L));
        assertTrue(RemoteControlPolicy.isExpired(2001L, 2000L));
    }
}
