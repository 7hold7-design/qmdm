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

package kz.qurity.mdm.launcher.helper;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.Registry;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.integration.okhttp3.OkHttpUrlLoader;
import com.bumptech.glide.load.engine.cache.DiskLruCacheFactory;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.module.AppGlideModule;

import java.io.File;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.server.UnsafeOkHttpClient;
import kz.qurity.mdm.launcher.util.InstallUtils;

import okhttp3.OkHttpClient;

/**
 * Конфигурация Glide для Qurity MDM.
 *
 * <p>Назначение — сохранить поведение, которое раньше давал {@code Picasso.OkHttp3Downloader}:
 * <ul>
 *   <li>подпись всех запросов к {@code /files/**} заголовком {@code X-Request-Signature}
 *       (тот же {@link InstallUtils#getRequestSignature(String)}, что и раньше);</li>
 *   <li>поддержка {@code BuildConfig.TRUST_ANY_CERTIFICATE} — доверие любому сертификату
 *       для локальной отладки в LAN (в релизе флаг {@code false});</li>
 *   <li>отдельный дисковый кэш изображений (аналог 50 МБ кэша Picasso).</li>
 * </ul>
 *
 * <p>Регистрация подключения OkHttp выполняется в {@link #registerComponents(Context, Glide, Registry)},
 * поэтому Glide использует именно наш клиент, а не встроенный {@code HttpUrlConnection}.
 */
@GlideModule
public class QmdmGlideModule extends AppGlideModule {

    private static final String TAG = "QmdmGlide";

    /** Каталог дискового кэша изображений внутри {@code getCacheDir()}. */
    private static final String IMAGE_CACHE_DIR = "image_cache";

    /** Размер дискового кэша изображений: 50 МБ (как было у Picasso). */
    private static final long IMAGE_CACHE_SIZE_BYTES = 50L * 1024L * 1024L;

    @Override
    public void applyOptions(@NonNull Context context, @NonNull GlideBuilder builder) {
        builder.setDiskCache(new DiskLruCacheFactory(() -> {
            File cacheDir = new File(context.getApplicationContext().getCacheDir(), IMAGE_CACHE_DIR);
            if (!cacheDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                cacheDir.mkdirs();
            }
            return cacheDir;
        }, IMAGE_CACHE_SIZE_BYTES));
    }

    @Override
    public void registerComponents(@NonNull Context context,
                                   @NonNull Glide glide,
                                   @NonNull Registry registry) {
        OkHttpClient client = buildHttpClient(context);
        registry.replace(GlideUrl.class, InputStream.class, new OkHttpUrlLoader.Factory(client));
    }

    /**
     * Создаёт OkHttp-клиент с той же политикой защиты, что использовалась в Picasso.
     */
    private static OkHttpClient buildHttpClient(Context context) {
        if (BuildConfig.TRUST_ANY_CERTIFICATE) {
            // Отладка в локальной сети: доверяем любому сертификату (как и раньше в Picasso).
            Log.i(TAG, "TRUST_ANY_CERTIFICATE=true: using unsafe client for image loading");
            return UnsafeOkHttpClient.getUnsafeOkHttpClient();
        }

        return new OkHttpClient.Builder()
                .connectTimeout(Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS)
                .readTimeout(Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS)
                .writeTimeout(Const.CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS)
                .addInterceptor(chain -> {
                    okhttp3.Request.Builder requestBuilder = chain.request().newBuilder();
                    String signature = InstallUtils.getRequestSignature(chain.request().url().toString());
                    if (signature != null) {
                        requestBuilder.addHeader("X-Request-Signature", signature);
                    }
                    return chain.proceed(requestBuilder.build());
                })
                .build();
    }
}
