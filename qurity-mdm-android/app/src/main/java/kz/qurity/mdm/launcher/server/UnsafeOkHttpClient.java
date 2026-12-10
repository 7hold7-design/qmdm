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

import android.annotation.SuppressLint;

import kz.qurity.mdm.launcher.Const;

import java.security.cert.CertificateException;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.OkHttpClient;

/**
 * «Доверяющий всем» HTTP-клиент — <b>осознанно небезопасная</b> реализация (существует именно для этого),
 * поэтому проверки {@code TrustAllX509TrustManager} / {@code CustomX509TrustManager} /
 * {@code BadHostnameVerifier} к ней по смыслу неприменимы — подавление фиксирует решение.
 *
 * <p><b>Безопасность обеспечивают условия вызова, а не этот класс:</b> оба потребителя
 * ({@code QmdmGlideModule}, {@code ServerServiceKeeper}) берут его только внутри
 * {@code if (BuildConfig.TRUST_ANY_CERTIFICATE)}, который в релизе обязан быть {@code false}
 * (.clinerules/04-security-mdm.md §5.1; {@code TRUST_ANY_CERTIFICATE=true} — только локальная LAN-отладка).
 */
@SuppressLint({"CustomX509TrustManager", "TrustAllX509TrustManager", "BadHostnameVerifier"})
public class UnsafeOkHttpClient {

    /**
     * Строитель «доверяющего всем» клиента (без валидации цепочки сертификатов).
     *
     * <p>Возвращает именно {@link OkHttpClient.Builder}, чтобы вызывающий код мог добавить
     * свои интерцепторы (например, {@code SignatureInterceptor}) — раньше метод отдавал
     * готовый клиент, и добавить подпись уже было нельзя.
     *
     * <p><b>Безопасность:</b> использовать ТОЛЬКО при {@code TRUST_ANY_CERTIFICATE=true}
     * для локальной LAN-отладки. В релизе флаг обязан быть {@code false}
     * (см. .clinerules/04-security-mdm.md §5.1).
     */
    public static OkHttpClient.Builder getUnsafeOkHttpClientBuilder() {
        try {
            // Create a trust manager that does not validate certificate chains
            final TrustManager[] trustAllCerts = new TrustManager[] {
                    new X509TrustManager() {
                        @Override
                        public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType) throws CertificateException {
                        }

                        @Override
                        public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType) throws CertificateException {
                        }

                        @Override
                        public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                            return new java.security.cert.X509Certificate[]{};
                        }
                    }
            };

            // Install the all-trusting trust manager
            final SSLContext sslContext = SSLContext.getInstance("SSL");
            sslContext.init(null, trustAllCerts, new java.security.SecureRandom());

            // Create an ssl socket factory with our all-trusting manager
            final SSLSocketFactory sslSocketFactory = sslContext.getSocketFactory();

            OkHttpClient.Builder builder = new OkHttpClient.Builder().
                    connectTimeout( Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS ).
                    readTimeout( Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS ).
                    writeTimeout( Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS );
            builder.sslSocketFactory(sslSocketFactory, (X509TrustManager)trustAllCerts[0]);
            builder.hostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(String hostname, SSLSession session) {
                    return true;
                }
            });

            return builder;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** Готовый «доверяющий всем» клиент (для мест, где интерцепторы не нужны). */
    public static OkHttpClient getUnsafeOkHttpClient() {
        return getUnsafeOkHttpClientBuilder().build();
    }
}