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

import retrofit2.Response;

/**
 * Null-safe разбор ответов Retrofit.
 *
 * <p><b>Зачем.</b> В коде много пар «primary → secondary»: при сбое обоих запросов
 * {@code response} остаётся {@code null}, а при успешном HTTP-статусе с пустым телом
 * {@code response.body()} тоже может быть {@code null} (например, {@code 204 No Content}).
 * Прямое обращение к {@code response.body().getStatus()} давало {@code NullPointerException}
 * в фоновом потоке — процесс падал, а лаунчер перезапускался
 * (см. memory-bank/activeContext.md §0.0.11, §0.0.12).
 *
 * <p>Использование: сначала {@link #isOkBody(Response)}, затем {@link #body(Response)}.
 */
public final class ResponseUtils {

    private ResponseUtils() {
        // утилитный класс
    }

    /** Тело ответа либо {@code null}, если ответа нет / запрос не успешен / тело отсутствует. */
    public static <T> T body(Response<T> response) {
        if (response == null || !response.isSuccessful()) {
            return null;
        }
        return response.body();
    }

    /** Успешен ли ответ И есть ли у него непустое тело. */
    public static <T> boolean isOkBody(Response<T> response) {
        return body(response) != null;
    }

    /** Код ответа либо {@code -1}, если ответа нет (безопасен для логов). */
    public static int code(Response<?> response) {
        return response != null ? response.code() : -1;
    }

    /** Успешен ли ответ (безопасен при {@code null}). */
    public static boolean isSuccessful(Response<?> response) {
        return response != null && response.isSuccessful();
    }
}
