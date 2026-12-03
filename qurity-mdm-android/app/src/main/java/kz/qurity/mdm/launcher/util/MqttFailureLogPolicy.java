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
 * Правило дедупликации WARN-логов о сбое подключения к MQTT-брокеру.
 *
 * <p><b>Проблема, которую решает правило.</b> При недоступном брокере
 * (закрытый порт, неверные учётные данные, отсутствие DNS) клиент не просто сообщает
 * об ошибке — он <b>переподключается без ограничения</b>:
 * {@code PushNotificationMqttWrapper.connect()} при каждой неудаче ставит
 * {@code ReconnectAfterFailureWorker} на +15 минут, тот снова вызывает {@code connect()},
 * снова получает {@code onFailure} и снова ставит задачу — цикл самоподдерживающийся.
 * Каждая итерация писала строку {@code MQTT connection failure} уровня {@code LOG_WARN}
 * в журнал устройства (а он синхронизируется с панелью), то есть <b>~96 одинаковых
 * предупреждений в сутки на устройство, бесконечно</b>. Плюс сторож зависания писа́л
 * ещё один WARN ({@code MQTT connection timeout, disconnecting}).
 *
 * <p><b>Решение.</b> О сбое сообщаем на уровне WARN только тогда, когда это <b>значимо</b>:
 * <ul>
 *   <li>соединение было установлено и оборвалось (переход «онлайн → офлайн»);</li>
 *   <li>это первый сбой в жизни процесса;</li>
 *   <li>прошёл интервал напоминания ({@link #DEFAULT_WARN_INTERVAL_MS}) с прошлого WARN.</li>
 * </ul>
 * Остальные повторы уходят только в logcat, а не в серверный журнал — панель не «тонет»
 * в однотипных записях, но и information-per-hour о сохраняющейся проблеме не теряется.
 *
 * <p>Логика чистая, без Android-API, поэтому покрыта JVM-тестами
 * ({@code MqttFailureLogPolicyTest}).
 */
public final class MqttFailureLogPolicy {

    /** Не чаще одного WARN-сообщения в час о повторяющихся сбоях подключения. */
    public static final long DEFAULT_WARN_INTERVAL_MS = 60L * 60L * 1000L;

    private MqttFailureLogPolicy() {
    }

    /**
     * Сообщать ли о сбое MQTT на уровне WARN (а не подавлять как повтор в окне).
     *
     * @param wasConnected   было ли соединение установлено до этого сбоя
     * @param lastWarnAtMs   время прошлого WARN-сообщения о сбое (epoch ms; {@code <=0} — не было)
     * @param nowMs          текущее время (epoch ms)
     */
    public static boolean shouldWarn(boolean wasConnected, long lastWarnAtMs, long nowMs) {
        return shouldWarn(wasConnected, lastWarnAtMs, nowMs, DEFAULT_WARN_INTERVAL_MS);
    }

    /**
     * Сообщать ли о сбое MQTT на уровне WARN с явным интервалом напоминания.
     *
     * @param warnIntervalMs окно подавления повторов, мс; неположительное значение трактуется
     *                       как {@link #DEFAULT_WARN_INTERVAL_MS}
     */
    public static boolean shouldWarn(boolean wasConnected, long lastWarnAtMs, long nowMs, long warnIntervalMs) {
        if (wasConnected) {
            // Связь была и оборвалась — это значимое событие, о нём сообщаем всегда.
            return true;
        }
        if (lastWarnAtMs <= 0L) {
            // Первый сбой (или о нём ещё не сообщали) — предупреждаем обязательно.
            return true;
        }
        long interval = warnIntervalMs > 0L ? warnIntervalMs : DEFAULT_WARN_INTERVAL_MS;
        // Напоминаем о сохраняющейся проблеме, но не чаще одного раза за окно.
        return (nowMs - lastWarnAtMs) >= interval;
    }
}
