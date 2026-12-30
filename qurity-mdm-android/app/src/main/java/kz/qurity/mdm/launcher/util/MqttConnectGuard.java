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

/**
 * Решение «подключаться или нет» для MQTT-канала — единственное место с этой логикой.
 *
 * <p>Зачем выделено отдельно: дефект 2026-12-14 (техдолг №50) — серия обновлений конфигурации
 * приводила к повторным {@code connect()} поверх живого (или уже переподключающегося) соединения.
 * Брокер перехватывал сессию с тем же {@code client id} («session taken over»), старая сторона
 * видела {@code connectionLost} и переподключалась — шторм ~2 подключения/с, после чего срабатывал
 * предохранитель и push-канал глох **до перезапуска приложения**.
 *
 * <p>Здесь — только решение по фактам, без обращения к Android/Paho, поэтому правило
 * проверяется JVM-тестами (эталон — {@code MqttRetryPolicy}).
 */
public final class MqttConnectGuard {

    /** Что делать с очередным запросом {@code connect()}. */
    public enum Decision {
        /** Канал не поднят, автопереподключения нет — подключаемся. */
        CONNECT,
        /** Уже подключены тем же соединением — ничего не делаем. */
        SKIP_ALREADY_CONNECTED,
        /** Идёт автоматическое переподключение Paho — не мешаем ему. */
        SKIP_AUTOMATIC_RECONNECT,
        /** Изменился keepalive — нужно переподключиться. */
        RECONNECT_KEEPALIVE,
        /** Изменились адрес/порт/тип push/идентификатор устройства — нужно переподключиться. */
        RECONNECT_IDENTITY
    }

    /**
     * Пауза перед «холодным» повтором после срабатывания предохранителя от цикла, секунды.
     * Раньше канал глох до перезапуска приложения; теперь клиент сбрасывается и поднимается сам.
     */
    public static final int LOOP_RESET_RETRY_SEC = 60;

    private MqttConnectGuard() {
    }

    /**
     * Решение по текущему состоянию канала.
     *
     * @param connected                  клиент считает себя подключённым ({@code isConnected()})
     * @param automaticReconnectInFlight Paho получил {@code connectionLost} и уже переподключается
     * @param identityChanged            изменились адрес/порт/тип push/идентификатор устройства
     * @param keepaliveChanged           изменился keepalive
     */
    public static Decision decide(boolean connected, boolean automaticReconnectInFlight,
                                  boolean identityChanged, boolean keepaliveChanged) {
        if (identityChanged) {
            return Decision.RECONNECT_IDENTITY;
        }
        if (connected) {
            return keepaliveChanged ? Decision.RECONNECT_KEEPALIVE : Decision.SKIP_ALREADY_CONNECTED;
        }
        if (automaticReconnectInFlight) {
            return Decision.SKIP_AUTOMATIC_RECONNECT;
        }
        return Decision.CONNECT;
    }

    /** Изменились ли параметры соединения (адрес, порт, тип push, client id). */
    public static boolean isIdentityChanged(String host, int port, String pushType, String deviceId,
                                           String currentHost, int currentPort, String currentPushType,
                                           String currentDeviceId) {
        return !equalsSafe(host, currentHost)
                || port != currentPort
                || !equalsSafe(pushType, currentPushType)
                || !equalsSafe(deviceId, currentDeviceId);
    }

    /**
     * Нужен ли принудительный переподключ из периодического воркера (страховка канала).
     *
     * <p><b>Дефект 2026-12-29 (устройство {@code RF8NA0A7SPB}, Android 10).</b> Если MQTT-клиент
     * оказался <b>не подключён</b> и при этом Paho <b>не</b> переподключается сам ({@code client}
     * равен {@code null} или {@code isConnected()==false} без {@code connectionLost}), то
     * 15-минутный {@code PushNotificationWorker} <b>не восстанавливал</b> канал:
     * {@code checkPingDeath()} возвращает {@code false}, когда клиент не подключён, поэтому
     * переподключения не происходило вообще. Push {@code configUpdated} до устройства не доходил,
     * а REST-опрос несёт только <i>команды</i> (не обновление конфигурации) — конфигурация
     * «застревала» до перезапуска приложения или 6-часового принудительного обновления.
     *
     * @param connected                  клиент считает себя подключённым ({@code isConnected()})
     * @param automaticReconnectInFlight Paho получил {@code connectionLost} и уже переподключается
     * @return {@code true} — канал мёртв и его нужно поднять воркером
     */
    public static boolean workerReconnectNeeded(boolean connected, boolean automaticReconnectInFlight) {
        return !connected && !automaticReconnectInFlight;
    }

    /** Сработал ли предохранитель от цикла переподключений. */
    public static boolean isConnectionLoop(int connectionsInWindow, int criticalCount) {
        return connectionsInWindow > criticalCount;
    }

    private static boolean equalsSafe(String first, String second) {
        return first == null ? second == null : first.equals(second);
    }
}
