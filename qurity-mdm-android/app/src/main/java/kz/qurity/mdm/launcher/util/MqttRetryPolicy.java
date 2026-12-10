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
 * Правила переподключения к MQTT-брокеру: «годна ли ещё текущая попытка подключения»
 * и «через сколько повторять после сбоя».
 *
 * <p><b>Дефект, который закрывает правило (измерен на {@code RF8N90KMN9J}, 2026-12-10).</b>
 * После перезагрузки push-канал поднимался только через <b>~19 минут</b> (успешное
 * {@code MqttConnection connect success!} — 12:01:36 при старте в 11:42:37):
 * <ol>
 *   <li>первая попытка идёт ещё в Direct Boot, когда DNS не готов ⇒ {@code UnknownHostException};
 *       переподключение через WorkManager в locked-режиме невозможно, и попытка <b>не повторялась</b>;</li>
 *   <li>следующая попытка стартовала в locked-режиме и «зависла» (флаг «идёт подключение»),
 *       из-за чего попытка подключения <b>уже после разблокировки</b> отбрасывалась
 *       ({@code MQTT connect already in progress … ignoring duplicate request});</li>
 *   <li>сторож снимал зависшую попытку только через 180 с и ставил повтор сразу на <b>900 с</b>.</li>
 * </ol>
 *
 * <p><b>Почему лестница, а не один интервал.</b> Пока соединения в этом процессе не было,
 * медленный повтор означает простой push-канала (команды {@code lock}/{@code reboot}/удалённое
 * управление доставляются только 15-минутным поллингом). Когда связь уже устанавливалась и
 * оборвалась, частые повторы лишь зашумят брокер — там уместны штатные 900 с.
 *
 * <p>Класс чистый (без Android-API), поэтому покрыт JVM-тестами
 * ({@code MqttRetryPolicyTest}, паттерн {@link MqttFailureLogPolicy}).
 */
public final class MqttRetryPolicy {

    /** Лестница повторов, пока соединение в этом процессе ни разу не установилось. */
    public static final int[] LADDER_SEC = {15, 30, 60, 120, 300};

    /** Интервал повторов, когда связь была установлена и оборвалась (не «долбим» брокер). */
    public static final int STEADY_STATE_SEC = 900;

    private MqttRetryPolicy() {
    }

    /**
     * Через сколько секунд повторить подключение после сбоя.
     *
     * @param everConnectedInProcess устанавливалось ли соединение хотя бы раз с момента старта процесса
     * @param consecutiveFailures     число сбоев подряд ({@code < 0} трактуется как 0)
     */
    public static int retryDelaySec(boolean everConnectedInProcess, int consecutiveFailures) {
        if (everConnectedInProcess) {
            return STEADY_STATE_SEC;
        }
        int index = Math.min(Math.max(consecutiveFailures, 0), LADDER_SEC.length - 1);
        return LADDER_SEC[index];
    }

    /**
     * Годна ли ещё текущая попытка подключения (иначе её можно сбросить и начать новую).
     *
     * <p>Два случая негодности:
     * <ul>
     *   <li>попытка стартовала в locked-режиме, а устройство уже разблокировано: в Direct Boot
     *       сеть/DNS могли быть недоступны, такая попытка заведомо не завершится и не должна
     *       блокировать подключение;</li>
     *   <li>попытка вообще не дала ответа дольше {@code staleMs}.</li>
     * </ul>
     *
     * @param attemptStartedAtMs время старта попытки (epoch ms)
     * @param nowMs              текущее время (epoch ms)
     * @param startedWhileLocked стартовала ли попытка до разблокировки пользователя
     * @param userUnlockedNow    разблокирован ли пользователь сейчас
     * @param staleMs            предельный возраст попытки без ответа, мс
     */
    public static boolean isAttemptStale(long attemptStartedAtMs, long nowMs, boolean startedWhileLocked,
                                         boolean userUnlockedNow, long staleMs) {
        if (startedWhileLocked && userUnlockedNow) {
            return true;
        }
        return (nowMs - attemptStartedAtMs) >= staleMs;
    }
}
