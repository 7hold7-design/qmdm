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

import android.util.Log;

import androidx.annotation.NonNull;

import java.util.concurrent.TimeUnit;

import kz.qurity.mdm.launcher.Const;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * Канал связи сессии через {@code wss} (WebSocket) на OkHttp (G10).
 *
 * <p><b>Почему WebSocket, а не WebRTC/Janus.</b> WebRTC требует {@code MediaProjection},
 * который показывает диалог согласия у экрана — Device Owner его снять не может, и для
 * безлюдного киоска это неприемлемо. WebSocket же использует уже имеющийся транспорт:
 * {@code okhttp3.WebSocket} входит в OkHttp 4.12, который в проекте есть, поэтому
 * <b>размер APK не растёт</b>. Разбор — {@code adr-004}.
 *
 * <p><b>Почему свой OkHttpClient, а не общий.</b> У сессии другой профиль таймаутов: кадры
 * уходят постоянно, но паузы возможны, поэтому короткий {@code readTimeout} из общего
 * клиента разрывал бы соединение. Вместо таймаута чтения — пинги, которые держат
 * соединение и раньше замечают обрыв.
 */
public final class OkHttpTransportChannel implements TransportChannel {

    /** Интервал пингов: держит соединение живым и позволяет раньше заметить обрыв. */
    private static final long PING_INTERVAL_SECONDS = 20;

    private final OkHttpClient client;
    private final String url;

    private volatile State state = State.CONNECTING;
    private volatile WebSocket webSocket;
    private volatile Listener listener;

    public OkHttpTransportChannel(OkHttpClient client, String url) {
        this.client = client;
        this.url = url;
    }

    /**
     * Собирает адрес потока для сессии.
     *
     * <p>Токен идёт в query-строке: контур устройств авторизуется токеном, а не JWT-заголовком,
     * поэтому это штатный путь (как у {@code EventSource} в панели). Соединение — по
     * {@code wss}/TLS, поэтому в сети токен не виден; риск попадания в логи прокси
     * зафиксирован в {@code adr-004} как осознанный компромисс.
     */
    public static String buildStreamUrl(String baseUrl, String streamPath, String token) {
        if (baseUrl == null || streamPath == null || token == null) {
            return null;
        }
        // https → wss, http → ws: иначе WebSocket не установится.
        String wsBase;
        if (baseUrl.startsWith("https://")) {
            wsBase = "wss://" + baseUrl.substring("https://".length());
        } else if (baseUrl.startsWith("http://")) {
            wsBase = "ws://" + baseUrl.substring("http://".length());
        } else {
            wsBase = baseUrl;
        }
        if (wsBase.endsWith("/")) {
            wsBase = wsBase.substring(0, wsBase.length() - 1);
        }
        return wsBase + streamPath + "?token=" + token;
    }

    /**
     * Строит клиент с профилем таймаутов сессии.
     *
     * <p><b>Почему {@code newBuilder()} от базового клиента.</b> Так сохраняются политика TLS
     * и <b>все интерцепторы</b> (включая {@code SignatureInterceptor}): новый «чистый» клиент
     * молча потерял бы подпись запросов, и ошибка проявилась бы как непонятный отказ сервера.
     * Меняем только то, что относится к длительной сессии: пинги и отсутствие таймаутов
     * чтения/записи (между кадрами сокет молчит, а короткий таймаут его бы разрывал).
     */
    public static OkHttpClient buildClient(OkHttpClient base) {
        return base.newBuilder()
                .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
                // Запрос рукопожатия — как у остальных запросов; чтение/запись после него
                // не ограничиваем: длительность сессии задаёт TTL, а не таймаут.
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(0, TimeUnit.MILLISECONDS)
                .build();
    }

    @Override
    public void connect(Listener listener) {
        this.listener = listener;
        this.state = State.CONNECTING;

        Request request = new Request.Builder()
                .url(url)
                .build();

        client.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(@NonNull WebSocket ws, @NonNull Response response) {
                webSocket = ws;
                state = State.OPEN;
                Listener l = listener;
                if (l != null) {
                    l.onOpen();
                }
            }

            @Override
            public void onMessage(@NonNull WebSocket ws, @NonNull String text) {
                Listener l = listener;
                if (l != null) {
                    l.onMessage(text);
                }
            }

            @Override
            public void onMessage(@NonNull WebSocket ws, @NonNull ByteString bytes) {
                // Бинарные сообщения от панели не используются: кадры идут только «к панели».
                Log.d(Const.LOG_TAG, "RemoteControl: unexpected binary message ignored");
            }

            @Override
            public void onClosing(@NonNull WebSocket ws, int code, @NonNull String reason) {
                ws.close(1000, null);
                state = State.CLOSED;
            }

            @Override
            public void onClosed(@NonNull WebSocket ws, int code, @NonNull String reason) {
                state = State.CLOSED;
                Listener l = listener;
                if (l != null) {
                    l.onClosed(reason);
                }
            }

            @Override
            public void onFailure(@NonNull WebSocket ws, @NonNull Throwable t, Response response) {
                state = State.FAILED;
                // Логируем только тип ошибки: сообщение может содержать адрес и токен.
                Log.w(Const.LOG_TAG, "RemoteControl: channel failed: " + t.getClass().getSimpleName());
                Listener l = listener;
                if (l != null) {
                    l.onFailure(t.getClass().getSimpleName());
                }
            }
        });
    }

    @Override
    public boolean sendFrame(byte[] jpeg) {
        WebSocket ws = webSocket;
        if (ws == null || state != State.OPEN || jpeg == null) {
            return false;
        }
        try {
            return ws.send(ByteString.of(jpeg));
        } catch (Throwable t) {
            Log.w(Const.LOG_TAG, "RemoteControl: send frame failed: " + t.getMessage());
            return false;
        }
    }

    @Override
    public boolean sendText(String text) {
        WebSocket ws = webSocket;
        if (ws == null || state != State.OPEN || text == null) {
            return false;
        }
        try {
            return ws.send(text);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void close() {
        WebSocket ws = webSocket;
        if (ws != null) {
            try {
                ws.close(1000, "session closed");
            } catch (Throwable ignored) {
                // Соединение могло уже быть закрыто — это не помеха завершению.
            }
        }
        state = State.CLOSED;
    }

    @Override
    public State getState() {
        return state;
    }
}
