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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты правила дедупликации WARN-логов о сбое MQTT ({@link MqttFailureLogPolicy}).
 *
 * <p>Почему это важные тесты: при недоступном брокере клиент переподключается каждые
 * 15 минут, и без дедупликации каждая попытка писала WARN в журнал устройства
 * (~96 одинаковых строк в сутки, бесконечно). Слишком «щедрое» правило возвращает флуд,
 * слишком «жадное» — скрывает от администратора факт потери push-канала.
 */
public class MqttFailureLogPolicyTest {

    private static final long HOUR = 60L * 60L * 1000L;

    @Test
    public void firstFailureAlwaysWarns() {
        // О сбое ещё не сообщали (lastWarnAt = 0) — предупреждаем.
        assertTrue(MqttFailureLogPolicy.shouldWarn(false, 0L, 1_000_000L));
    }

    @Test
    public void connectionLossAlwaysWarns() {
        // Соединение было и оборвалось — значимо даже сразу после прошлого WARN.
        assertTrue(MqttFailureLogPolicy.shouldWarn(true, 1_000_000L, 1_000_001L));
    }

    @Test
    public void repeatedFailureWithinWindowIsSuppressed() {
        // Повтор в пределах окна подавления (10 минут после WARN) — не флудим.
        long lastWarn = 1_000_000L;
        assertFalse(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + 10 * 60 * 1000L));
    }

    @Test
    public void repeatedFailureAfterWindowWarnsAgain() {
        // Окно истекло (напоминание раз в час) — снова предупреждаем.
        long lastWarn = 1_000_000L;
        assertTrue(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + HOUR));
        assertTrue(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + HOUR + 1L));
    }

    @Test
    public void boundaryOfWindowIsInclusive() {
        // Ровно на границе окна — уже предупреждаем.
        long lastWarn = 5_000_000L;
        assertTrue(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + HOUR));
        assertFalse(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + HOUR - 1L));
    }

    @Test
    public void customIntervalIsRespected() {
        long lastWarn = 1_000L;
        long interval = 5 * 60 * 1000L;
        assertFalse(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + interval - 1L, interval));
        assertTrue(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + interval, interval));
    }

    @Test
    public void nonPositiveIntervalFallsBackToDefault() {
        // Защита от «выключенного» окна: 0/отрицательное значение не должно включать флуд.
        long lastWarn = 1_000_000L;
        assertFalse(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + 10L, 0L));
        assertFalse(MqttFailureLogPolicy.shouldWarn(false, lastWarn, lastWarn + 10L, -1L));
    }
}
