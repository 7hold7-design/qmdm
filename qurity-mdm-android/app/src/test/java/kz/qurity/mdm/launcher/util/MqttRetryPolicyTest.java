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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты правила переподключения к MQTT ({@link MqttRetryPolicy}).
 *
 * <p>Почему это важные тесты: ошибка в интервале повтора измеряется минутами простоя
 * push-канала (замер 2026-12-10 — 19 минут после перезагрузки), а ошибка в признаке
 * «попытка негодна» либо блокирует подключение, либо рвёт уже установленное.
 */
public class MqttRetryPolicyTest {

    private static final long STALE_MS = 90_000L;

    @Test
    public void firstFailureAfterBootRetriesQuickly() {
        // Соединения в этом процессе ещё не было (штатная ситуация сразу после загрузки) —
        // повтор через 15 с, а не через 15 минут.
        assertEquals(15, MqttRetryPolicy.retryDelaySec(false, 0));
    }

    @Test
    public void ladderGrowsAndIsCapped() {
        assertEquals(15, MqttRetryPolicy.retryDelaySec(false, 0));
        assertEquals(30, MqttRetryPolicy.retryDelaySec(false, 1));
        assertEquals(60, MqttRetryPolicy.retryDelaySec(false, 2));
        assertEquals(120, MqttRetryPolicy.retryDelaySec(false, 3));
        assertEquals(300, MqttRetryPolicy.retryDelaySec(false, 4));
        // Верхняя ступень не растёт дальше.
        assertEquals(300, MqttRetryPolicy.retryDelaySec(false, 5));
        assertEquals(300, MqttRetryPolicy.retryDelaySec(false, 99));
    }

    @Test
    public void steadyStateUsesLongInterval() {
        // Связь была и оборвалась — повторяем редко, чтобы не зашумлять брокер.
        assertEquals(900, MqttRetryPolicy.retryDelaySec(true, 0));
        assertEquals(900, MqttRetryPolicy.retryDelaySec(true, 7));
    }

    @Test
    public void negativeFailureCountTreatedAsFirst() {
        assertEquals(15, MqttRetryPolicy.retryDelaySec(false, -5));
    }

    @Test
    public void attemptStartedWhileLockedIsStaleAfterUnlock() {
        // Попытка стартовала в locked-режиме (DNS недоступен), устройство уже разблокировано —
        // попытка негодна сразу, независимо от возраста (иначе ждём 90 с и теряем минуты).
        assertTrue(MqttRetryPolicy.isAttemptStale(1_000_000L, 1_000_010L, true, true, STALE_MS));
    }

    @Test
    public void lockedAttemptIsNotStaleWhileStillLocked() {
        assertFalse(MqttRetryPolicy.isAttemptStale(1_000_000L, 1_000_010L, true, false, STALE_MS));
    }

    @Test
    public void hungAttemptBecomesStaleByAge() {
        assertTrue(MqttRetryPolicy.isAttemptStale(1_000_000L, 1_000_000L + STALE_MS, false, true, STALE_MS));
        assertFalse(MqttRetryPolicy.isAttemptStale(1_000_000L, 1_000_000L + STALE_MS - 1L, false, true, STALE_MS));
    }

    @Test
    public void healthyAttemptIsNotStale() {
        // Молодая попытка в разблокированном устройстве — считаем, что она ещё может завершиться.
        assertFalse(MqttRetryPolicy.isAttemptStale(1_000_000L, 1_000_005L, false, true, STALE_MS));
    }
}
