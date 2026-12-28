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

package kz.qurity.mdm.launcher.server;

import android.content.Context;

import com.fasterxml.jackson.databind.ObjectMapper;
import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import retrofit2.Retrofit;
import retrofit2.converter.jackson.JacksonConverterFactory;

public class ServerServiceKeeper {

    private static ServerService serverServiceInstance;
    private static ServerService secondaryServerServiceInstance;

    /**
     * Контекст приложения для подписи запросов.
     *
     * <p>Сервисы Retrofit создаются статически, поэтому контекст запоминается при первом
     * обращении ({@link #getServerServiceInstance(Context)} / {@link #createServerService}).
     * Хранится именно application-контекст — это исключает утечку Activity.
     */
    private static volatile Context signatureContext;

    // This is called after changing the server URL
    public static void resetServices() {
        serverServiceInstance = null;
        secondaryServerServiceInstance = null;
    }

    public static ServerService getServerServiceInstance(Context context) {
        rememberContext(context);
        if ( serverServiceInstance == null ) {
            try {
                serverServiceInstance = createServerService(SettingsHelper.getInstance(context).getBaseUrl());
            } catch (Exception e) {
                // "Invalid URL" exception. We must not be here but in the case we are here,
                // avoid crash loop by replacing the URL to the default one
                serverServiceInstance = createServerService(BuildConfig.BASE_URL);
            }
        }

        return serverServiceInstance;
    }

    public static ServerService getSecondaryServerServiceInstance(Context context) {
        rememberContext(context);
        if ( secondaryServerServiceInstance == null ) {
            try {
                secondaryServerServiceInstance = createServerService(SettingsHelper.getInstance(context).getSecondaryBaseUrl());
            } catch (Exception e) {
                // Here we can go if the secondary base URL is invalid
                // In this case, just return a copy of the primary instance
                secondaryServerServiceInstance = getServerServiceInstance(context);
            }
        }

        return secondaryServerServiceInstance;
    }

    /** Запоминает application-контекст (нужен для подписи запросов). */
    private static void rememberContext(Context context) {
        if (context != null && signatureContext == null) {
            signatureContext = context.getApplicationContext();
        }
    }

    // Made public for downloading from third party servers
    public static ServerService createServerService( String baseUrl ) {
        return createBuilder( baseUrl ).build().create( ServerService.class );
    }

    private static Retrofit.Builder createBuilder( String baseUrl ) {
        Retrofit.Builder builder = new Retrofit.Builder();

        builder.client(baseClient());

        builder.baseUrl( baseUrl )
                .addConverterFactory( JacksonConverterFactory.create( new ObjectMapper()) );

        return builder;
    }

    /**
     * Базовый HTTP-клиент: та же политика TLS и подписи, что у остальных запросов.
     *
     * <p><b>Зачем отдельный метод.</b> WebSocket-соединение сессии удалённого управления
     * (G10) должно доверять тем же сертификатам, что и REST-контур ({@code TRUST_ANY_CERTIFICATE}
     * учитывается здесь, а не дублируется в транспорте). Раньше клиент создавался только внутри
     * {@link #createBuilder(String)} — то есть «достать» его для сокета было нельзя, и появился
     * бы второй клиент со своей политикой TLS: расхождение, которое заметили бы уже в бою.
     */
    public static OkHttpClient baseClient() {
        OkHttpClient.Builder clientBuilder;
        if (BuildConfig.TRUST_ANY_CERTIFICATE) {
            // ВНИМАНИЕ: небезопасный клиент — только для локальной отладки (LAN, self-signed).
            clientBuilder = UnsafeOkHttpClient.getUnsafeOkHttpClientBuilder();
        } else {
            clientBuilder = new OkHttpClient.Builder()
                    .connectTimeout(Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS)
                    .readTimeout(Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS)
                    .writeTimeout(Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS);
        }

        // Подпись запросов (X-Signature/X-Timestamp) для контура /rest/** — независимо от
        // политики TLS. Подпись — per-device ключ (ADR-030); прежний общий секрет
        // (X-Request-Signature) и SHA-1 не используются (ADR-031).
        clientBuilder.addInterceptor(new SignatureInterceptor(signatureContext));

        return clientBuilder.build();
    }
}
