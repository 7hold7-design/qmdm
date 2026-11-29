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

/**
 * Канал связи с сервером в сессии удалённого управления (G10).
 *
 * <p><b>Почему интерфейс, а не напрямую OkHttp WebSocket.</b> Разрыв соединения, таймаут,
 * отказ сервера — самые частые события в такой сессии, и именно они определяют, закроется
 * ли сессия корректно. Проверять это на живом сокете каждый раз (с пересборкой и установкой
 * APK) слишком дорого, а фейком — дёшево и воспроизводимо.
 *
 * <p>Реализация — {@code OkHttpTransportChannel} на {@code okhttp3.WebSocket}: эта
 * библиотека уже в APK (OkHttp 4.12), поэтому добавление транспорта не увеличивает размер
 * приложения.
 */
public interface TransportChannel {

    /** Состояние канала. */
    enum State {
        /** Соединение устанавливается. */
        CONNECTING,
        /** Готово к обмену. */
        OPEN,
        /** Закрыто (штатно или из-за сбоя). */
        CLOSED,
        /** Получили отказ. */
        FAILED
    }

    /** Колбэк канала: реализация обязана вызывать его из одного фонового потока. */
    interface Listener {
        /** Соединение открыто — можно отправлять кадры. */
        void onOpen();

        /** Пришло текстовое сообщение управления (жест/клавиша/текст). */
        void onMessage(String text);

        /** Канал закрылся: код и причина (для журнала и причины завершения сессии). */
        void onClosed(String reason);

        /** Сбой канала (сеть, протокол) — сессию нужно закрыть с причиной {@code ERROR}. */
        void onFailure(String reason);
    }

    /** Открывает соединение. Возврат метода — только «запрос принят», итог придёт в колбэк. */
    void connect(Listener listener);

    /** Отправляет бинарный кадр (JPEG). */
    boolean sendFrame(byte[] jpeg);

    /** Отправляет текстовое сообщение (служебное; кадры — только бинарь). */
    boolean sendText(String text);

    /** Закрывает соединение штатно. */
    void close();

    /** Текущее состояние (для проверок и журнала). */
    State getState();
}
