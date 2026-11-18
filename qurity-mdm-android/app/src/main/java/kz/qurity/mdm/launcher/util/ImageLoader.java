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

import android.content.Context;
import android.graphics.Bitmap;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.FutureTarget;

/**
 * Обёртка над Glide для случаев, когда нужен именно {@link Bitmap}
 * (например, установка обоев через {@code WallpaperManager.setBitmap}).
 *
 * <p>Все сетевые запросы идут через {@code QmdmGlideModule}, поэтому к запросам
 * автоматически добавляется подпись {@code X-Request-Signature} для {@code /files/**}
 * (и учитывается {@code BuildConfig.TRUST_ANY_CERTIFICATE}).
 *
 * <p><b>Все методы этого класса блокирующие</b> — вызывать только из фонового потока
 * (например, из {@code AsyncTask.doInBackground} или {@code Worker}).
 */
public final class ImageLoader {

    private ImageLoader() {
    }

    /**
     * Загружает изображение в полном разрешении (без масштабирования под View).
     *
     * @param context любой контекст; внутри используется application context,
     *                поэтому вызов безопасен из фонового потока
     * @param url     адрес изображения
     * @return {@link FutureTarget}, у которого нужно вызвать {@link FutureTarget#get()}
     */
    public static FutureTarget<Bitmap> submit(Context context, String url) {
        return Glide.with(context.getApplicationContext())
                .asBitmap()
                .load(url)
                .submit();
    }

    /**
     * Загружает изображение только из кэша (без обращения к сети).
     * Аналог {@code Picasso.NetworkPolicy.OFFLINE}.
     */
    public static FutureTarget<Bitmap> submitFromCache(Context context, String url) {
        return Glide.with(context.getApplicationContext())
                .asBitmap()
                .load(url)
                .onlyRetrieveFromCache(true)
                .submit();
    }

    /**
     * Освобождает ресурсы, связанные с target. Вызывать в {@code finally}
     * после работы с {@link #submit(Context, String)}.
     */
    public static void clear(Context context, FutureTarget<?> target) {
        if (target == null) {
            return;
        }
        try {
            Glide.with(context.getApplicationContext()).clear(target);
        } catch (Exception ignored) {
            // Кэш может быть уже очищен (например, после смены конфигурации)
        }
    }
}
