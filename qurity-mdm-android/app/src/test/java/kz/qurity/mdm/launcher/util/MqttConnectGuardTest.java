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
 * Тесты правила переподключения MQTT (техдолг №50, дефект 2026-12-14).
 *
 * <p>Проверяем именно решение, из-за которого возникал шторм «session taken over»: повторный
 * {@code connect()} при уже живом соединении или во время автоматического переподключения Paho.
 */
public class MqttConnectGuardTest {

    @Test
    public void connectsWhenChannelIsDownAndNoReconnectInFlight() {
        assertEquals(MqttConnectGuard.Decision.CONNECT,
                MqttConnectGuard.decide(false, false, false, false));
    }

    @Test
    public void skipsWhenAlreadyConnectedWithSameKeepalive() {
        assertEquals(MqttConnectGuard.Decision.SKIP_ALREADY_CONNECTED,
                MqttConnectGuard.decide(true, false, false, false));
    }

    @Test
    public void reconnectsWhenKeepaliveChanged() {
        assertEquals(MqttConnectGuard.Decision.RECONNECT_KEEPALIVE,
                MqttConnectGuard.decide(true, false, false, true));
    }

    @Test
    public void skipsWhilePahoReconnectsItself() {
        // Ключевой случай дефекта: connect() приходит, когда Paho уже переподключается.
        // Повторный connect() создал бы вторую сессию с тем же client id => «session taken over».
        assertEquals(MqttConnectGuard.Decision.SKIP_AUTOMATIC_RECONNECT,
                MqttConnectGuard.decide(false, true, false, false));
    }

    @Test
    public void identityChangeWinsOverOtherSignals() {
        assertEquals(MqttConnectGuard.Decision.RECONNECT_IDENTITY,
                MqttConnectGuard.decide(true, true, true, false));
    }

    @Test
    public void identityIsUnchangedForEqualParameters() {
        assertFalse(MqttConnectGuard.isIdentityChanged("host", 31000, "mqttWorker", "dev1",
                "host", 31000, "mqttWorker", "dev1"));
    }

    @Test
    public void identityChangesOnHostPortTypeOrDeviceId() {
        assertTrue(MqttConnectGuard.isIdentityChanged("host2", 31000, "mqttWorker", "dev1",
                "host", 31000, "mqttWorker", "dev1"));
        assertTrue(MqttConnectGuard.isIdentityChanged("host", 31001, "mqttWorker", "dev1",
                "host", 31000, "mqttWorker", "dev1"));
        assertTrue(MqttConnectGuard.isIdentityChanged("host", 31000, "mqttAlarm", "dev1",
                "host", 31000, "mqttWorker", "dev1"));
        assertTrue(MqttConnectGuard.isIdentityChanged("host", 31000, "mqttWorker", "dev2",
                "host", 31000, "mqttWorker", "dev1"));
    }

    @Test
    public void identityHandlesNullsAsEqual() {
        assertFalse(MqttConnectGuard.isIdentityChanged(null, 0, null, null, null, 0, null, null));
        assertTrue(MqttConnectGuard.isIdentityChanged(null, 0, null, "dev1", null, 0, null, null));
    }

    @Test
    public void loopFuseTripsOnlyAboveLimit() {
        assertFalse(MqttConnectGuard.isConnectionLoop(15, 15));
        assertTrue(MqttConnectGuard.isConnectionLoop(16, 15));
    }

    @Test
    public void workerReconnectsWhenChannelDownAndNoAutoReconnect() {
        // Дефект 2026-12-29 (RF8NA0A7SPB): канал мёртв, Paho сам не переподключается —
        // 15-минутный воркер ОБЯЗАН поднять канал (иначе configUpdated не доходит).
        assertTrue(MqttConnectGuard.workerReconnectNeeded(false, false));
    }

    @Test
    public void workerDoesNotReconnectWhenConnected() {
        // Живое соединение: повторный connect() запрещён (дубль сессии, техдолг №50).
        assertFalse(MqttConnectGuard.workerReconnectNeeded(true, false));
    }

    @Test
    public void workerDoesNotReconnectWhilePahoReconnectsItself() {
        // Идёт автопереподключение Paho — не мешаем ему.
        assertFalse(MqttConnectGuard.workerReconnectNeeded(false, true));
    }
}
