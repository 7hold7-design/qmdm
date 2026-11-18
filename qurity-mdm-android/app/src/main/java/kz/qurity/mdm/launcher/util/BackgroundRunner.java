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

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

import kz.qurity.mdm.launcher.Const;

/**
 * Замена устаревшего {@code android.os.AsyncTask} для задач вида
 * «сетевой запрос → результат в главном потоке».
 *
 * <p><b>Зачем это нужно (Sprint 6, Партии 3–5).</b> Часть кода использует паттерн
 * request/response с <i>синхронным продолжением</i>: {@code doInBackground()} выполняет
 * запрос, а {@code onPostExecute()} в главном потоке продолжает пайплайн
 * ({@code ConfigUpdater} → {@code uiNotifier.onConfigLoaded()}, запуск {@code reboot} и т.д.).
 * Такую работу нельзя переложить на {@link androidx.work.WorkManager}: результат нужен
 * «сейчас же», в текущем состоянии объекта {@code ConfigUpdater}, и продолжение обязано
 * исполняться в главном потоке. Здесь WorkManager дал бы регресс (потеря порядка/состояния).
 *
 * <p><b>Семантика максимально повторяет {@code AsyncTask} (API 11+):</b>
 * <ul>
 *   <li>задачи выполняются <b>последовательно</b> одним потоком (serial executor, как
 *       {@code SERIAL_EXECUTOR} у {@code AsyncTask});</li>
 *   <li>{@link #doInBackground} — в фоновом потоке, {@link #onPostExecute} — в главном;</li>
 *   <li>если {@link #doInBackground} бросил исключение, {@link #onPostExecute} не вызывается
 *       (исключение логируется) — как и в {@code AsyncTask}.</li>
 * </ul>
 *
 * <p><b>Когда использовать WorkManager, а не этот класс:</b> для отложенной/гарантированной
 * фоновой работы (очереди отправки, периодический heartbeat) — см. {@code RemoteLogWorker},
 * {@code SendDeviceInfoWorker}, {@code LocationSenderWorker}. {@code BackgroundRunner} — только
 * для «запрос → немедленное продолжение в UI».
 *
 * @param <Params> тип входных параметров {@link #doInBackground}
 * @param <Progress> тип промежуточного прогресса (оставлен для совместимости сигнатуры)
 * @param <Result> тип результата, передаётся в {@link #onPostExecute}
 */
public abstract class BackgroundRunner<Params, Progress, Result> {

    // Один поток — воспроизводит последовательное выполнение AsyncTask (SERIAL_EXECUTOR).
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "qmdm-background");
            thread.setDaemon(true);
            return thread;
        }
    });

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    /**
     * Fire-and-forget выполнение задачи в фоне — аналог {@code AsyncTask.execute(Runnable)}.
     *
     * <p>Задача идёт в тот же single-thread executor, что и {@link #execute(Object[])}, поэтому
     * сохраняется последовательность (как в serial-executor `AsyncTask`). Callback в главный
     * поток не выполняется.
     *
     * <p><b>Direct Boot:</b> {@link java.util.concurrent.ExecutorService} и {@link Handler} доступны
     * и в locked-режиме (в отличие от `WorkManager`, чьё состояние лежит в CE), поэтому метод
     * пригоден для команд, выполняемых до разблокировки (reboot/passwordReset/wipeData).
     */
    public static void run(final Runnable task) {
        if (task == null) {
            return;
        }
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    task.run();
                } catch (Throwable t) {
                    Log.e(Const.LOG_TAG, "BackgroundRunner: task failed: " + t.getMessage(), t);
                }
            }
        });
    }

    /** Выполняется в фоновом потоке. Аналог {@code AsyncTask.doInBackground}. */
    protected abstract Result doInBackground(Params... params);

    /** Выполняется в главном потоке после завершения {@link #doInBackground}. */
    protected void onPostExecute(Result result) {
    }

    /**
     * Запускает задачу: {@link #doInBackground} — в фоне, затем {@link #onPostExecute} — в главном потоке.
     * Сигнатура совпадает с {@code AsyncTask.execute(...)}, поэтому call-sites не меняются.
     */
    @SafeVarargs
    public final BackgroundRunner<Params, Progress, Result> execute(final Params... params) {
        final Params[] args = params;
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                final Result result;
                try {
                    result = doInBackground(args);
                } catch (Throwable t) {
                    // Как и в AsyncTask: при исключении onPostExecute не вызывается. Но, в отличие
                    // от «молчаливого» AsyncTask, логируем причину — иначе сбой не диагностируется.
                    Log.e(Const.LOG_TAG, "BackgroundRunner: doInBackground failed: " + t.getMessage(), t);
                    return;
                }
                MAIN_HANDLER.post(new Runnable() {
                    @Override
                    public void run() {
                        onPostExecute(result);
                    }
                });
            }
        });
        return this;
    }
}
