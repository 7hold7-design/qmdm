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

package kz.qurity.mdm.launcher.server;

import android.content.Context;
import android.util.Log;

import java.io.IOException;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.CryptoHelper;
import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.Buffer;

/**
 * Подписывает запросы к серверу (контур {@code /rest/**}) заголовками
 * {@code X-Signature} и {@code X-Timestamp}.
 *
 * <p><b>Каноническая строка</b> (должна совпадать с серверной проверкой
 * {@code HmacSignatureValidator}):
 * <pre>
 * METHOD + "\n" + URI + "\n" + TIMESTAMP + "\n" + BODY
 * </pre>
 * где {@code URI} — путь без query (как {@code HttpServletRequest#getRequestURI()}),
 * {@code BODY} — тело как есть (пустая строка, если тела нет).
 *
 * <p>Алгоритм — HMAC-SHA256, Base64. Секрет берётся из {@link BuildConfig#REQUEST_SIGNATURE}
 * (на следующем шаге планируется перенос в KeyStore/EncryptedSharedPreferences).
 *
 * <p>Интерцептор применяется ко всем запросам OkHttp, поэтому подпись получают и те
 * эндпоинты, которые ранее отправлялись без неё ({@code sendLogs}, {@code sendDetailedInfo},
 * {@code sendLocations}, подтверждения команд и т.д.).
 */
public class SignatureInterceptor implements Interceptor {

    private final Context context;

    public SignatureInterceptor(Context context) {
        this.context = context != null ? context.getApplicationContext() : null;
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        Request original = chain.request();

        // Подпись отключена, пока серверная часть не выкатана (см. build.gradle).
        if (!BuildConfig.SEND_SIGNATURE) {
            return chain.proceed(original);
        }

        // Подпись нужна только для контура устройств.
        String path = original.url().encodedPath();
        if (path == null || !path.contains("/rest/")) {
            return chain.proceed(original);
        }

        // Приём содержимого артефакта (B3) исключён из подписи: тело БИНАРНОЕ, а HMAC
        // строится по телу как UTF-8-строке. Чтение снимка экрана в строку испортило бы
        // его, а подпись всё равно не совпала бы с серверной (сервер этот путь тоже
        // исключает — qmdm.security.signature-exempt-paths). Авторизация — одноразовый
        // токен в пути.
        if (path.contains("/rest/artifacts/upload/")) {
            return chain.proceed(original);
        }

        String timestamp = Long.toString(System.currentTimeMillis());
        String body = readBody(original);

        String stringToSign = original.method() + "\n"
                + path + "\n"
                + timestamp + "\n"
                + body;

        String secret = getSharedSecret();
        if (secret == null || secret.isEmpty()) {
            // Секрет недоступен — не подписываем (сервер в режиме наблюдения пропустит,
            // а при строгом режиме вернёт 401, что будет видно в логах).
            Log.w(Const.LOG_TAG, "SignatureInterceptor: shared secret is empty, skipping signature");
            return chain.proceed(original);
        }

        String signature = CryptoHelper.getHmacSha256Base64(secret, stringToSign);
        if (signature == null) {
            return chain.proceed(original);
        }

        Request signed = original.newBuilder()
                .header("X-Signature", signature)
                .header("X-Timestamp", timestamp)
                .build();

        return chain.proceed(signed);
    }

    /** Читает тело запроса, если оно есть (для GET/HEAD тела нет). */
    private String readBody(Request request) {
        RequestBody requestBody = request.body();
        if (requestBody == null) {
            return "";
        }
        try {
            Buffer buffer = new Buffer();
            requestBody.writeTo(buffer);
            return buffer.readUtf8();
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "SignatureInterceptor: failed to read request body", e);
            return "";
        }
    }

    /** Общий секрет подписи (в будущем — из KeyStore). */
    private String getSharedSecret() {
        return BuildConfig.REQUEST_SIGNATURE;
    }
}
