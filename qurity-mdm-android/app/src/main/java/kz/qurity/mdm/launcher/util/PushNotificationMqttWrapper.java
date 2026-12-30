/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2019 Headwind Solutions LLC (http://h-sms.com)
 * Modified by Qurity MDM: rebranded and modified for Qurity MDM (see NOTICE).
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

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.PushMessageJson;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.worker.PushNotificationProcessor;
import kz.qurity.mdm.launcher.util.StorageHelper;
import org.eclipse.paho.android.service.MqttAndroidClient;
import org.eclipse.paho.android.service.MqttAndroidConnectOptions;
import org.eclipse.paho.android.service.PingDeathDetector;
import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.json.JSONObject;

import java.net.URL;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class PushNotificationMqttWrapper {
    private static PushNotificationMqttWrapper instance;

    private MqttAndroidClient client;
    private int currentKeepaliveTime = -1;
    // Параметры текущего соединения: по ним решаем, нужно ли переподключаться (техдолг №50).
    private String currentHost;
    private int currentPort;
    private String currentPushType;
    private String currentDeviceId;
    /**
     * Paho получил {@code connectionLost} и переподключается сам ({@code setAutomaticReconnect(true)}).
     * Второй {@code connect()} в этот момент создаёт ВТОРУЮ сессию с тем же {@code client id}:
     * брокер перехватывает сессию, старая сторона видит обрыв и переподключается — шторм
     * «session taken over» (дефект 2026-12-14, техдолг №50). Пока флаг поднят, {@code connect()}
     * не трогает соединение: автопереподключение само подпишется в {@code connectComplete()}.
     */
    private volatile boolean automaticReconnectInFlight = false;
    private Handler handler = new Handler(Looper.getMainLooper());
    private Handler connectHangupMonitorHandler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver debugReceiver;
    private Context context;
    private boolean needProcessConnectExtended;

    // Анти-флуд логов (см. MqttFailureLogPolicy): при недоступном брокере клиент
    // переподключается каждые 15 минут, и без дедупликации каждая неудача писала WARN
    // «MQTT connection failure» в журнал устройства (~96 строк/сутки, бесконечно).
    private boolean mqttWasConnected = false;
    private long lastMqttFailureWarnAt = 0L;
    private int suppressedMqttFailures = 0;

    // Состояние переподключения (см. MqttRetryPolicy). Без него после перезагрузки push-канал
    // восстанавливался только через ~19 минут: неудачная попытка в Direct Boot не повторялась,
    // «зависшая» попытка в locked-режиме отбрасывала подключение уже после разблокировки,
    // а повтор после 180-секундного таймаута ставился сразу на 900 с (замер RF8N90KMN9J, 2026-12-10).
    private boolean everConnectedInProcess = false;
    private int consecutiveConnectFailures = 0;
    private volatile int attemptSeq = 0;
    private boolean attemptStartedWhileLocked = false;
    private Runnable pendingLockedRetry;

    private static final String WORKER_TAG_MQTT_RECONNECT = "kz.qurity.mdm.launcher.WORK_TAG_MQTT_RECONNECT";

    // Быстрый повтор при локальном «залипшем» состоянии MqttService (32110 =
    // REASON_CODE_CONNECT_IN_PROGRESS): это НЕ сбой сети, ждать 15 минут незачем.
    private static final int MQTT_CONNECT_IN_PROGRESS_RETRY_SEC = 15;

    // Сторож «зависшего» подключения. Раньше было 30 с — оказалось мало: на мобильной сети
    // первый SYN к нестандартному порту часто теряется, и TCP-handshake завершается лишь после
    // ретраев. Доказано на RF8N90KMN9J (2026-11-30): брокер принимал соединение через 1–5 минут
    // после «Do Real connect!», а сторож рубил попытку на 30-й секунде ⇒ CONNACK/subscribe не
    // происходили и push-команды не доходили. Ядро само ограничивает connect (~127 с), сторож —
    // лишь страховка от «вечного» зависания callback'ов.
    private static final int MQTT_CONNECT_TIMEOUT_MS = 180000;

    // Попытка, которая вообще не получила ни onSuccess, ни onFailure, считается «протухшей» —
    // иначе флаг connectInProgress блокировал бы новые подключения вплоть до сторожа.
    // Так бывает при старте в Direct Boot (locked): resolve DNS не завершается, а после
    // разблокировки устройству нужно подключиться немедленно (наблюдалось на RF8N90KMN9J).
    // Признак негодности вынесен в правило MqttRetryPolicy.isAttemptStale(): попытка,
    // стартовавшая в locked-режиме, снимается сразу после разблокировки, а не ждёт эти 90 с.
    private static final long MQTT_CONNECT_STALE_MS = 90000;

    // Идёт ли прямо сейчас попытка подключения. Защита от одновременных connect()
    // из разных точек (ConfigUpdater, PushNotificationWorker, worker реконнекта):
    // MqttService держит MqttConnection по стабильному clientHandle (deviceId+URI),
    // и второй connect получил бы ТОТ ЖЕ клиент в состоянии «подключается».
    private volatile boolean connectInProgress = false;
    private volatile long connectStartedAtMs = 0L;

    // If more than 20 connections per minute, we are stopping:
    // this is a sign that two devices with the same ID are registered
    private List<Long> connectionLoopProtectionArray = new LinkedList<>();
    private static final int CONNECTION_LOOP_PROTECTION_TIME_MS = 60000;
    private static final int CONNECTION_LOOP_CRITICAL_COUNT = 15;

    private PushNotificationMqttWrapper() {
    }

    public static PushNotificationMqttWrapper getInstance() {
        if (instance == null) {
            instance = new PushNotificationMqttWrapper();
        }
        return instance;
    }


    public synchronized void connect(final Context context, String host, int port, String pushType, int keepaliveTime,
                        final String deviceId, final Runnable onSuccess, final Runnable onFailure) {
        if (connectInProgress) {
            long age = System.currentTimeMillis() - connectStartedAtMs;
            if (!MqttRetryPolicy.isAttemptStale(connectStartedAtMs, System.currentTimeMillis(),
                    attemptStartedWhileLocked, StorageHelper.isUserUnlocked(context), MQTT_CONNECT_STALE_MS)) {
                // Параллельный connect() привёл бы к REASON_CODE_CONNECT_IN_PROGRESS (32110)
                // и «залипанию» соединения в MqttService — повтор игнорируем.
                RemoteLogger.log(context, Const.LOG_DEBUG,
                        "MQTT connect already in progress (" + age + " ms), ignoring duplicate request");
                return;
            }
            // Попытка негодна по двум причинам: (1) она вообще не дала ответа — например, старт
            // в Direct Boot, где resolve DNS не вернулся; (2) она стартовала в locked-режиме, а
            // устройство уже разблокировано — в Direct Boot сеть недоступна, такая попытка
            // заведомо не завершится и НЕ должна блокировать подключение (иначе после перезагрузки
            // канал ждал 900-секундный повтор; дефект измерен 2026-12-10).
            RemoteLogger.log(context, Const.LOG_INFO,
                    "MQTT previous connect attempt stale (" + age + " ms, locked=" + attemptStartedWhileLocked
                            + "), resetting");
            // Снимаем сторож прежней попытки: иначе он сработал бы позже и сбросил уже
            // установленное новое соединение.
            connectHangupMonitorHandler.removeCallbacksAndMessages(null);
            releaseClient();
            connectInProgress = false;
        }
        this.context = context;
        cancelReconnectionAfterFailure(context);

        // Транспорт TLS (ADR-029, техдолг №34): внешний путь «устройство → брокер» шифруется.
        // Все вызывающие передают BuildConfig.MQTT_PORT (plaintext-порт, для совместимости
        // сигнатуры в 6+ точках вызова); фактический порт соединения вычисляется ЗДЕСЬ —
        // единая точка, поэтому MqttConnectGuard и identity-проверка видят уже TLS-порт.
        // Параметр `port` НЕ переприсваиваем: он захватывается лямбдами-reconnect
        // (должен оставаться effectively final). Переходный период: на брокере слушают ОБА
        // порта (plaintext 1883 остаётся), но клиент ходит только по TLS.
        final int effectivePort = BuildConfig.MQTT_TLS_PORT;

        int effectiveKeepalive = ServerConfig.PUSH_OPTIONS_MQTT_WORKER.equals(pushType)
                ? Const.DEFAULT_PUSH_WORKER_KEEPALIVE_TIME_SEC
                : keepaliveTime;

        // Решение «подключаться или нет» вынесено в чистое правило MqttConnectGuard (JVM-тесты):
        // дефект №50 родился именно здесь — повторный connect() создавал дубль сессии.
        boolean identityChanged = MqttConnectGuard.isIdentityChanged(host, effectivePort, pushType, deviceId,
                currentHost, currentPort, currentPushType, currentDeviceId);
        MqttConnectGuard.Decision decision = MqttConnectGuard.decide(
                client != null && client.isConnected(), automaticReconnectInFlight, identityChanged,
                currentKeepaliveTime != effectiveKeepalive);
        switch (decision) {
            case SKIP_ALREADY_CONNECTED:
                // Канал жив и параметры те же — типичный случай обновления конфигурации, которое
                // push не затрагивает. Переподключение здесь и создавало дубль сессии.
                if (onSuccess != null) handler.post(onSuccess);
                return;
            case SKIP_AUTOMATIC_RECONNECT:
                RemoteLogger.log(context, Const.LOG_DEBUG,
                        "MQTT automatic reconnect in flight, ignoring duplicate connect request");
                if (onSuccess != null) handler.post(onSuccess);
                return;
            case RECONNECT_KEEPALIVE:
                RemoteLogger.log(context, Const.LOG_INFO,
                        "MQTT keepalive changed " + currentKeepaliveTime + " -> " + effectiveKeepalive + ", reconnecting");
                disconnect(context);
                break;
            case RECONNECT_IDENTITY:
                RemoteLogger.log(context, Const.LOG_INFO,
                        "MQTT connection parameters changed, reconnecting");
                releaseClient();
                break;
            case CONNECT:
            default:
                break;
        }
        currentKeepaliveTime = effectiveKeepalive;
        currentHost = host;
        currentPort = effectivePort;
        currentPushType = pushType;
        currentDeviceId = deviceId;
        automaticReconnectInFlight = false;
        RemoteLogger.log(context, Const.LOG_DEBUG,
                "MQTT connect: pushType=" + pushType + ", keepalive=" + effectiveKeepalive);

        MqttAndroidConnectOptions connectOptions = new MqttAndroidConnectOptions();
        connectOptions.setAutomaticReconnect(true);
        connectOptions.setKeepAliveInterval(keepaliveTime);
        connectOptions.setCleanSession(false);
        if (pushType.equals(ServerConfig.PUSH_OPTIONS_MQTT_WORKER)) {
            // Direct Boot: WorkerPingSender использует WorkManager (CE-хранилище) и не может
            // работать до разблокировки — принудительно берём AlarmPingSender.
            if (StorageHelper.isUserUnlocked(context)) {
                connectOptions.setPingType(MqttAndroidConnectOptions.PING_WORKER);
                // For worker, keepalive time cannot be less than 15 minutes
                connectOptions.setKeepAliveInterval(Const.DEFAULT_PUSH_WORKER_KEEPALIVE_TIME_SEC);
            } else {
                Log.i(Const.LOG_TAG, "MQTT connect while locked: forcing PING_ALARM instead of PING_WORKER");
                connectOptions.setPingType(MqttAndroidConnectOptions.PING_ALARM);
                connectOptions.setKeepAliveInterval(Const.DEFAULT_PUSH_ALARM_KEEPALIVE_TIME_SEC);
            }
        } else {
            connectOptions.setPingType(MqttAndroidConnectOptions.PING_ALARM);
            connectOptions.setKeepAliveInterval(keepaliveTime);
        }
        connectOptions.setUserName("qmdm");
        // Пароль брокера — только из конфигурации сборки (QMDM_MQTT_PASSWORD, задаётся в
        // local.properties и совпадает с MQTT_PASSWORD на сервере). Прежний fallback на
        // SHA-1 от REQUEST_SIGNATURE удалён (ADR-031 §2 п.9): он тиражировал SHA-1 и
        // завязывал MQTT на общий секрет. Пустое значение — брокер без пароля (не наш контур).
        String mqttPassword = BuildConfig.MQTT_PASSWORD;
        connectOptions.setPassword(mqttPassword == null ? new char[0] : mqttPassword.toCharArray());
        // TLS-транспорт (ADR-029, техдолг №34). Сертификат брокера — публичный wildcard
        // *.qrity.kz (Sectigo), поэтому проверяется СИСТЕМНЫМ trust store Android, и
        // раздача CA через G9 не нужна. Кастомный SSLSocketFactory НЕ ставим намеренно:
        // Paho 1.2.5 по умолчанию использует SSLSocketFactory.getDefault() и выполняет
        // проверку имени хоста (SAN) — именно это закрывает уязвимость hostname-verification,
        // которой не было в Paho 1.2.0. Свой TrustManager «доверять всему» здесь запрещён
        // (04 §5, ADR-029 §3).
        String serverUri = "ssl://" + host + ":" + effectivePort;

        if (client != null) {
            // Here we go after reconnection.
            // Полный сброс предыдущего клиента. Важно: unregisterResources() лишь отвязывает
            // сервис, но НЕ удаляет MqttConnection из MqttService. Из-за стабильного
            // clientHandle (deviceId + URI) следующее подключение получило бы ТОТ ЖЕ
            // «залипший» MqttAsyncClient и падало бы с 32110 (CONNECT_IN_PROGRESS) —
            // подписка не выполнялась и push-канал оставался мёртвым (дефект найден на
            // RF8N90KMN9J 2026-11-30). releaseClient() выполняет полный disconnect().
            releaseClient();
        }

        // Номер попытки присваивается ДО создания клиента: callback'и (connectionLost/
        // connectComplete) должны понимать, принадлежат ли они ещё актуальному клиенту.
        final int myAttempt = ++attemptSeq;
        client = new MqttAndroidClient(context, serverUri, deviceId);
        client.setTraceEnabled(true);
        client.setDefaultMessageListener(mqttMessageListener);
        setupDebugging(context);

        // We need to re-subscribe after reconnection. This is required because server may be not persistent
        // so after the server restart all subscription info is lost
        client.setCallback(new MqttCallbackExtended() {

            @Override
            public void connectionLost(Throwable cause) {
                if (myAttempt != attemptSeq) {
                    // Обрыв клиента прошлой попытки: код его уже сбросил, реагировать не нужно —
                    // иначе появился бы третий клиент с тем же client id.
                    return;
                }
                // Paho с setAutomaticReconnect(true) поднимет соединение сам: запоминаем это,
                // чтобы connect() в это время не создавал вторую сессию (техдолг №50).
                automaticReconnectInFlight = true;
                Log.d(Const.LOG_TAG, "MQTT connection lost, automatic reconnect in flight");
            }

            @Override
            public void messageArrived(String topic, MqttMessage message) throws Exception {
            }

            @Override
            public void deliveryComplete(IMqttDeliveryToken token) {
            }


            @Override
            public void connectComplete(boolean reconnect, String serverURI) {
                automaticReconnectInFlight = false;
                if (myAttempt != attemptSeq) {
                    // Событие клиента прошлой попытки: подписку выполняет актуальный клиент.
                    return;
                }
                if (reconnect && currentKeepaliveTime > 0) {
                    int configKeepalive = computeConfigKeepalive(context);
                    if (currentKeepaliveTime != configKeepalive) {
                        RemoteLogger.log(context, Const.LOG_INFO,
                                "Paho auto-reconnect used stale keepalive " + currentKeepaliveTime
                                        + ", expected " + configKeepalive + ", forcing full reconnect");
                        String host, pushType; int port;
                        try {
                            URL url = new URL(SettingsHelper.getInstance(context).getBaseUrl());
                            host = url.getHost();
                            port = BuildConfig.MQTT_PORT;
                            pushType = SettingsHelper.getInstance(context).getConfig().getPushOptions();
                            String deviceId = SettingsHelper.getInstance(context).getDeviceId();
                            disconnect(context);
                            connect(context, host, port, pushType, configKeepalive, deviceId, null, null);
                            return;
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                }
                if (reconnect || needProcessConnectExtended) {
                    RemoteLogger.log(context, Const.LOG_VERBOSE, "Reconnect complete");
                    if (checkConnectionLoop()) {
                        subscribe(context, deviceId, null, null);
                    } else {
                        resetAfterConnectionLoop(context);
                    }
                }
            }
        });

        try {
            needProcessConnectExtended = false;
            connectInProgress = true;
            connectStartedAtMs = System.currentTimeMillis();
            attemptStartedWhileLocked = !StorageHelper.isUserUnlocked(context);
            // Номер попытки присвоен выше, перед созданием клиента: поздние callback'и
            // снятой попытки не должны трогать новый клиент.

            // If connection hangs up, consider it as failure and continue the flow
            connectHangupMonitorHandler.postDelayed(() -> {
                if (myAttempt != attemptSeq) {
                    // Попытка снята (устарела) — её сторож больше не хозяин клиента.
                    return;
                }
                connectInProgress = false;
                logMqttFailure(context, "connection timeout after " + (MQTT_CONNECT_TIMEOUT_MS / 1000) + " s");
                // Полный сброс (а не только disconnect()): снимает «залипшее» соединение из
                // MqttService, чтобы следующая попытка стартовала с чистого клиента.
                releaseClient();
                scheduleReconnectionAfterFailure(context, host, effectivePort, pushType, keepaliveTime, deviceId);
                if (onFailure != null) {
                    handler.post(onFailure);
                }
            }, MQTT_CONNECT_TIMEOUT_MS);

            client.connect(connectOptions, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken asyncActionToken) {
                    if (myAttempt != attemptSeq) {
                        // Ответ пришёл от снятой попытки — клиент уже принадлежит новой.
                        return;
                    }
                    // We believe that if connect is successful, subscribe() won't hang up
                    connectHangupMonitorHandler.removeCallbacksAndMessages(null);
                    connectInProgress = false;
                    subscribe(context, deviceId, onSuccess, onFailure);
                }

                @Override
                public void onFailure(IMqttToken asyncActionToken, Throwable e) {
                    if (myAttempt != attemptSeq) {
                        // Сбой снятой попытки: не планируем повтор и не трогаем новый клиент.
                        return;
                    }
                    e.printStackTrace();
                    connectHangupMonitorHandler.removeCallbacksAndMessages(null);
                    connectInProgress = false;
                    // We fail here but Mqtt client tries to reconnect and we need to subscribe
                    // after connection succeeds. This is done in the extended callback client.
                    // The flag needProcessConnectExtended prevents duplicate subscribe after
                    // successful connection
                    needProcessConnectExtended = true;
                    if (isConnectInProgress(e)) {
                        // 32110 (REASON_CODE_CONNECT_IN_PROGRESS): в MqttService «залипло»
                        // подключение. Это ЛОКАЛЬНОЕ состояние, а не сбой сети — сбрасываем
                        // клиент (disconnect() удаляет MqttConnection из сервиса) и повторяем
                        // быстро, а не через 15 минут и не «сбоем».
                        RemoteLogger.log(context, Const.LOG_INFO,
                                "MQTT connect already in progress (32110): resetting connection, retry in "
                                        + MQTT_CONNECT_IN_PROGRESS_RETRY_SEC + " sec");
                        releaseClient();
                        scheduleReconnectionAfterFailure(context, host, effectivePort, pushType, keepaliveTime, deviceId,
                                MQTT_CONNECT_IN_PROGRESS_RETRY_SEC);
                    } else {
                        logMqttFailure(context, describeFailure(e));
                        scheduleReconnectionAfterFailure(context, host, effectivePort, pushType, keepaliveTime, deviceId);
                    }
                    if (onFailure != null) {
                        handler.post(onFailure);
                    }
                }
            });


        } catch (MqttException e) {
            e.printStackTrace();
            connectInProgress = false;
            if (onFailure != null) {
                handler.post(onFailure);
            }
        }
    }

    private boolean checkConnectionLoop() {
        Long now = System.currentTimeMillis();
        // Remove old items
        for (int n = 0; n < connectionLoopProtectionArray.size(); n++) {
            if (connectionLoopProtectionArray.get(n) < now - CONNECTION_LOOP_PROTECTION_TIME_MS) {
                connectionLoopProtectionArray.remove(n);
                n--;
            }
        }
        connectionLoopProtectionArray.add(now);
        return connectionLoopProtectionArray.size() <= CONNECTION_LOOP_CRITICAL_COUNT;
    }

    /**
     * Реакция на предохранитель от цикла переподключений (техдолг №50).
     *
     * <p>Раньше здесь писалось «You have multiple devices with ID=…» и делался только
     * {@code disconnect()}. Сообщение вводило в заблуждение: второй сессии <b>одного</b> client id
     * достаточно — брокер перехватывает такие сессии, а клиент видит это как обрыв. Хуже того,
     * канал оставался мёртвым <b>до перезапуска приложения</b> (push не доходил, команды приезжали
     * только 15-минутным опросом).
     *
     * <p>Теперь: полный сброс клиента (снимает «залипшее» соединение из {@code MqttService}),
     * очистка окна предохранителя и чистый повтор через {@link MqttConnectGuard#LOOP_RESET_RETRY_SEC} —
     * канал восстанавливается сам.
     */
    private void resetAfterConnectionLoop(Context context) {
        int connectionsPerMinute = connectionLoopProtectionArray.size();
        RemoteLogger.log(context, Const.LOG_ERROR,
                "MQTT reconnection loop detected (" + connectionsPerMinute
                        + " connections per minute with the same client id): resetting client; retry in "
                        + MqttConnectGuard.LOOP_RESET_RETRY_SEC + " sec");
        connectionLoopProtectionArray.clear();
        automaticReconnectInFlight = false;
        connectInProgress = false;
        connectHangupMonitorHandler.removeCallbacksAndMessages(null);
        releaseClient();
        scheduleReconnectionAfterFailure(context, currentHost, currentPort, currentPushType,
                currentKeepaliveTime, currentDeviceId, MqttConnectGuard.LOOP_RESET_RETRY_SEC);
    }

    /**
     * Логирование сбоя подключения к MQTT с дедупликацией (см. {@link MqttFailureLogPolicy}).
     *
     * <p>WARN пишется только когда сбой значим (обрыв после успешного соединения, первая
     * неудача либо прошёл интервал напоминания). Повторы в пределах окна уходят только
     * в logcat: иначе самоподдерживающийся цикл переподключения раз в 15 минут заливал
     * журнал устройства одинаковыми строками (панель показывала тысячи предупреждений).
     */
    private void logMqttFailure(Context context, String reason) {
        // Счётчик сбоев подряд питает правило повтора (см. MqttRetryPolicy): пока соединения
        // в этом процессе не было, повторяем быстро (15..300 с), а не через 900 с.
        consecutiveConnectFailures++;
        long now = System.currentTimeMillis();
        if (MqttFailureLogPolicy.shouldWarn(mqttWasConnected, lastMqttFailureWarnAt, now)) {
            String suffix = suppressedMqttFailures > 0
                    ? " (suppressed repeats: " + suppressedMqttFailures + ")" : "";
            RemoteLogger.log(context, Const.LOG_WARN, "MQTT connection failure: " + reason + suffix);
            lastMqttFailureWarnAt = now;
            suppressedMqttFailures = 0;
        } else {
            suppressedMqttFailures++;
            // Повтор в окне: только logcat, без записи в серверный журнал (см. MqttFailureLogPolicy).
            Log.d(Const.LOG_TAG, "MQTT connection failure (repeated): " + reason);
        }
        mqttWasConnected = false;
    }

    /**
     * Короткое описание причины сбоя для журнала.
     *
     * <p>Только тип и текст исключения (например, «MqttException: Unable to connect to server»)
     * длиной до 200 символов. Пароль брокера в сообщениях Paho не фигурирует, но ограничение
     * длины защищает от попадания в лог длинного стекового текста.
     */
    private String describeFailure(Throwable e) {
        if (e == null) {
            return "unknown";
        }
        String name = e.getClass().getSimpleName();
        String message = e.getMessage();
        String text = (message == null || message.isEmpty()) ? name : name + ": " + message;
        // Корневая причина часто и есть самое важное (например, UnknownHostException при старте
        // в Direct Boot) — иначе в журнале видно только «MqttException».
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root != e) {
            String rootMessage = root.getMessage();
            text = text + " <- " + root.getClass().getSimpleName()
                    + (rootMessage == null || rootMessage.isEmpty() ? "" : ": " + rootMessage);
        }
        return text.length() > 200 ? text.substring(0, 200) : text;
    }

    private IMqttMessageListener mqttMessageListener = new IMqttMessageListener() {
        @Override
        public void messageArrived(String topic, final MqttMessage message) throws Exception {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        JSONObject obj = new JSONObject(new String(message.getPayload()));
                        String messageType = obj.getString("messageType");
                        PushMessageJson msg = new PushMessageJson(messageType, obj.optJSONObject("payload"));
                        PushNotificationProcessor.process(msg, context);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            });

        }
    };

    private void subscribe(final Context context, final String deviceId, final Runnable onSuccess, final Runnable onFailure) {
        try {
            // Topic is deviceId
            client.subscribe(deviceId, 2, mqttMessageListener);
            // Устанавливаем точку отсчёта для детектора "смерти ping": сразу после подключения
            // счётчик ещё пуст, и без этого checkPingDeath() давал ложное срабатывание.
            PingDeathDetector.getInstance().registerPing();
            // Подключение состоялось — следующий сбой снова значим (сообщаем на WARN).
            mqttWasConnected = true;
            suppressedMqttFailures = 0;
            // Канал поднялся: возвращаемся к «штатному» интервалу повторов (см. MqttRetryPolicy).
            everConnectedInProcess = true;
            consecutiveConnectFailures = 0;
            if (onSuccess != null) {
                RemoteLogger.log(context, Const.LOG_DEBUG, "MQTT connection established");
                handler.post(onSuccess);
            }
        } catch (Exception e) {
            e.printStackTrace();
            RemoteLogger.log(context, Const.LOG_DEBUG, "Exception while subscribing: " + e.getMessage());
            if (onFailure != null) {
                handler.post(onFailure);
            }
        }
    }

    private void setupDebugging(Context context) {
        if (debugReceiver == null) {
            debugReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    try {
                        String errorMessage = intent != null ? intent.getStringExtra("MqttService.errorMessage") : null;
                        if (errorMessage != null) {
                            Log.d(Const.LOG_TAG, intent.getStringExtra("MqttService.traceTag") + " " + errorMessage);
                        }
                    } catch (Throwable e) {
                        Log.w(Const.LOG_TAG, "MQTT debug receiver error: " + e.getMessage());
                    }
                }
            };
            LocalBroadcastManager.getInstance(context).registerReceiver(debugReceiver, new IntentFilter("MqttService.callbackToActivity.v0"));
        }
    }

    public synchronized void disconnect(Context context) {
        cancelReconnectionAfterFailure(context);
        RemoteLogger.log(context, Const.LOG_DEBUG, "MQTT client disconnected by user request");
        connectInProgress = false;
        currentKeepaliveTime = -1;
        mqttWasConnected = false;
        releaseClient();
        try {
            LocalBroadcastManager.getInstance(context).unregisterReceiver(debugReceiver);
        } catch (Exception e) {
            // Ресивер мог быть не зарегистрирован (повторный disconnect) — это норма.
            Log.d(Const.LOG_TAG, "MQTT disconnect: debug receiver was not registered");
        }
        debugReceiver = null;
    }

    /**
     * Полный сброс MQTT-клиента.
     *
     * <p>Ключевой момент — {@code MqttAndroidClient.disconnect()}: он вызывает
     * {@code MqttService.disconnect()}, который <b>удаляет</b> {@code MqttConnection} из карты
     * сервиса. Без этого из-за стабильного clientHandle (deviceId + URI) следующее подключение
     * получило бы тот же «залипший» {@code MqttAsyncClient} и падало бы с
     * {@code REASON_CODE_CONNECT_IN_PROGRESS} (32110): подписка не выполнялась, push-команды
     * не доходили (дефект найден на RF8N90KMN9J 2026-11-30). {@code unregisterResources()}
     * этого не делает — он лишь отвязывает сервис.
     */
    private void releaseClient() {
        MqttAndroidClient toRelease = client;
        client = null;
        if (toRelease == null) {
            return;
        }
        try {
            toRelease.disconnect();
        } catch (Exception e) {
            Log.d(Const.LOG_TAG, "MQTT release: disconnect failed: " + e.getMessage());
        }
        try {
            toRelease.unregisterResources();
        } catch (Exception e) {
            Log.d(Const.LOG_TAG, "MQTT release: unregisterResources failed: " + e.getMessage());
        }
    }

    /** Причина сбоя — «подключение уже выполняется» (Paho reason code 32110). */
    private static boolean isConnectInProgress(Throwable e) {
        return e instanceof MqttException
                && ((MqttException) e).getReasonCode() == MqttException.REASON_CODE_CONNECT_IN_PROGRESS;
    }

    private void cancelReconnectionAfterFailure(Context context) {
        // Новая попытка подключения (или явный disconnect) отменяет и «внутренний» повтор,
        // запланированный для locked-режима.
        Runnable pending = pendingLockedRetry;
        if (pending != null) {
            handler.removeCallbacks(pending);
            pendingLockedRetry = null;
        }
        // Direct Boot: WorkManager недоступен до разблокировки (его состояние — в CE-хранилище).
        if (!StorageHelper.isUserUnlocked(context)) {
            return;
        }
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(WORKER_TAG_MQTT_RECONNECT);
    }

    private void scheduleReconnectionAfterFailure(Context context, String host, int port,
                                                  String pushType, int keepaliveTime, final String deviceId) {
        // -1 ⇒ интервал выбирает правило (см. MqttRetryPolicy): пока соединения в этом процессе
        // не было — короткая лестница, иначе штатные 900 с.
        scheduleReconnectionAfterFailure(context, host, port, pushType, keepaliveTime, deviceId, -1);
    }

    private void scheduleReconnectionAfterFailure(Context context, String host, int port,
                                                  String pushType, int keepaliveTime, final String deviceId,
                                                  int delaySec) {
        int delay = delaySec > 0 ? delaySec : MqttRetryPolicy.retryDelaySec(everConnectedInProcess, consecutiveConnectFailures);
        // Direct Boot: WorkManager недоступен до разблокировки (его состояние — в CE-хранилище),
        // но «ничего не делать» нельзя: иначе неудача в locked-режиме оставляла push-канал мёртвым
        // до разблокировки (замер 2026-12-10: 19 минут без push). Служба в locked-режиме жива,
        // поэтому повторяем в процессе.
        if (!StorageHelper.isUserUnlocked(context)) {
            RemoteLogger.log(context, Const.LOG_INFO,
                    "Postponing MQTT reconnection (WorkManager unavailable in Direct Boot); in-process retry in "
                            + delay + " sec");
            scheduleInProcessRetry(context, host, port, pushType, keepaliveTime, deviceId, delay);
            return;
        }
        RemoteLogger.log(context, Const.LOG_INFO, "Scheduling MQTT reconnection in " + delay + " sec");
        Data data = new Data.Builder()
                .putString("host", host)
                .putInt("port", port)
                .putString("pushType", pushType)
                .putInt("keepalive", keepaliveTime)
                .putString("deviceId", deviceId)
                .build();
        OneTimeWorkRequest queryRequest =
                new OneTimeWorkRequest.Builder(PushNotificationMqttWrapper.ReconnectAfterFailureWorker.class)
                        .addTag(Const.WORK_TAG_COMMON)
                        // ВАЖНО: вычисленная задержка `delay`, а не исходный `delaySec`.
                        // Здесь стоял `delaySec`, который из 6-аргументной перегрузки приходит как -1:
                        // setInitialDelay(-1) = «повторить немедленно», поэтому при недоступном брокере
                        // ReconnectAfterFailureWorker перезапускался без паузы (петля ~5 раз/с), а каждое
                        // переподключение пересоздавало MQTT-клиент и пере-постило foreground-уведомление
                        // (дефект на RF8N90KMN9J, 2026-12-13: поток «сообщений» и вибрации).
                        .setInitialDelay(delay, TimeUnit.SECONDS)
                        .setInputData(data)
                        .build();
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniqueWork(WORKER_TAG_MQTT_RECONNECT,
                ExistingWorkPolicy.REPLACE, queryRequest);
    }

    /**
     * Повтор подключения «в процессе» — для locked-режима, где WorkManager недоступен
     * (его состояние лежит в CE-хранилище).
     *
     * <p>Планируется только один такой повтор, и любая новая попытка подключения (или явный
     * {@link #disconnect(Context)}) его отменяет через
     * {@link #cancelReconnectionAfterFailure(Context)}. Механизм — обычный {@code Handler}
     * главного потока, тот же, что используется для callback'ов подключения (процесс лаунчера
     * в locked-режиме жив: он показывает экран ожидания разблокировки).
     */
    private void scheduleInProcessRetry(final Context context, final String host, final int port,
                                        final String pushType, final int keepaliveTime, final String deviceId,
                                        int delaySec) {
        Runnable previous = pendingLockedRetry;
        if (previous != null) {
            handler.removeCallbacks(previous);
        }
        final Context appContext = context.getApplicationContext();
        pendingLockedRetry = new Runnable() {
            @Override
            public void run() {
                pendingLockedRetry = null;
                connect(appContext, host, port, pushType, keepaliveTime, deviceId, null, null);
            }
        };
        handler.postDelayed(pendingLockedRetry, delaySec * 1000L);
    }

    public static class ReconnectAfterFailureWorker extends Worker {

        private Context context;

        public ReconnectAfterFailureWorker(
                @NonNull final Context context,
                @NonNull WorkerParameters params) {
            super(context, params);
            this.context = context;
        }

        @NonNull
        @Override
        public Result doWork() {
            Data data = getInputData();
            PushNotificationMqttWrapper.getInstance().connect(context, data.getString("host"),
                    data.getInt("port", 0), data.getString("pushType"),
                    data.getInt("keepalive", Const.DEFAULT_PUSH_ALARM_KEEPALIVE_TIME_SEC),
                    data.getString("deviceId"), null, null);
            return Result.success();
        }
    }
    public int getCurrentKeepalive() {
        return currentKeepaliveTime;
    }

    /**
     * Поднят ли канал: клиент подключён <b>или</b> Paho уже переподключается сам.
     *
     * <p>Важно: {@code automaticReconnectInFlight} в приоритете — пока Paho сам переподключается,
     * повторный {@code connect()} запрещён (иначе дубль сессии с тем же client id, техдолг №50).
     */
    public boolean isConnectedOrReconnecting() {
        boolean connected = client != null && client.isConnected();
        return connected || automaticReconnectInFlight;
    }

    /**
     * Нужно ли воркеру принудительно поднять канал (страховка от «мёртвого» MQTT).
     *
     * <p>Дефект 2026-12-29 ({@code RF8NA0A7SPB}): 15-минутный {@code PushNotificationWorker}
     * не восстанавливал канал, если клиент не подключён и Paho не переподключается сам —
     * {@code checkPingDeath()} в этом случае возвращает {@code false}. Решение вынесено в чистую
     * {@link MqttConnectGuard#workerReconnectNeeded(boolean, boolean)} (JVM-тесты).
     */
    public boolean needsWorkerReconnect() {
        boolean connected = client != null && client.isConnected();
        return MqttConnectGuard.workerReconnectNeeded(connected, automaticReconnectInFlight);
    }
    public boolean checkPingDeath() {
        // If not connected, ping is not working so we return false
        return client != null && client.isConnected() && PingDeathDetector.getInstance().detectPingDeath();
    }
    public static int computeConfigKeepalive(Context context) {
        ServerConfig config = SettingsHelper.getInstance(context).getConfig();
        if (config == null) return Const.DEFAULT_PUSH_ALARM_KEEPALIVE_TIME_SEC;
        if (ServerConfig.PUSH_OPTIONS_MQTT_WORKER.equals(config.getPushOptions())) {
            return Const.DEFAULT_PUSH_WORKER_KEEPALIVE_TIME_SEC;
        }
        Integer k = config.getKeepaliveTime();
        return (k != null && k >= 30) ? k : Const.DEFAULT_PUSH_ALARM_KEEPALIVE_TIME_SEC;
    }
}
