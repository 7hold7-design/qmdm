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

package kz.qurity.mdm.launcher.pro.service;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Захват снимка экрана через {@link AccessibilityService#takeScreenshot} (B3).
 *
 * <p><b>Почему именно так, а не {@code MediaProjection}.</b> {@code takeScreenshot} появился
 * в <b>Android 11 (API 30)</b> и работает <b>тихо</b> — без диалога согласия. У
 * {@code MediaProjection} (API 21+) диалог обязателен: для парка киосков это неприемлемо,
 * потому что снимок делается по запросу администратора, когда у экрана никого нет. Именно
 * поэтому сервер отказывает команде при {@code apiLevel < 30} (409) — честный отказ вместо
 * команды, которая заведомо не выполнится.
 *
 * <p><b>Поток.</b> {@code takeScreenshot} асинхронный: результат приходит в callback. Чтобы
 * не размазывать асинхронность по воркеру, здесь ожидание на {@link CountDownLatch} —
 * метод вызывается из фонового потока WorkManager, поэтому блокировка допустима. Таймаут
 * обязателен: при выключенном или сбойном accessibility-сервисе callback может не прийти,
 * и без таймаута поток повис бы до убийства процесса.
 *
 * <p><b>Чего этот класс НЕ делает.</b> Он не включает accessibility-сервис и не правит
 * системные настройки: {@code SystemUtils.autoSetAccessibilityPermission} перезаписывает
 * {@code ENABLED_ACCESSIBILITY_SERVICES} целиком и снёс бы уже включённые сервисы. Если наш
 * сервис не активен — возвращается понятная ошибка; включение сервиса — задача развёртывания.
 */
public final class ScreenshotCapture {

    /** Снимок доступен только с этой версии Android (AccessibilityService.takeScreenshot). */
    public static final int MIN_API_LEVEL = 30;

    /** Ожидание callback: дольше ждать смысла нет — снимок либо есть, либо нет. */
    private static final long TIMEOUT_SECONDS = 10;

    /**
     * Код {@code takeScreenshot}: интервал между снимками слишком мал (платформенный rate-limit,
     * ~1 снимок в секунду). Это <b>не дефект</b>, а ограничение платформы — повтор с задержкой
     * проходит (доказано спайком G10, см. `.clinerules/01-android-client.md` §2.15).
     */
    public static final int ERROR_INTERVAL_TIME_SHORT = 3;

    private ScreenshotCapture() {
        // утилитный класс
    }

    /** Поддерживает ли текущее устройство тихий снимок. */
    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R;
    }

    /** Результат захвата: либо файл, либо причина отказа (текст для панели). */
    public static final class Result {
        private final File file;
        private final String error;
        private final Integer errorCode;

        private Result(File file, String error, Integer errorCode) {
            this.file = file;
            this.error = error;
            this.errorCode = errorCode;
        }

        static Result ok(File file) {
            return new Result(file, null, null);
        }

        static Result error(String message) {
            return new Result(null, message, null);
        }

        /** Отказ с кодом платформы — нужен, чтобы отличить временный rate-limit от постоянного. */
        static Result error(int code, String message) {
            return new Result(null, message, code);
        }

        public boolean isSuccess() {
            return file != null;
        }

        public File getFile() {
            return file;
        }

        /** Причина отказа (без содержимого экрана) — уходит в отчёт о статусе. */
        public String getError() {
            return error;
        }

        /**
         * Отказ временный и его стоит повторить. Сейчас это только
         * {@link #ERROR_INTERVAL_TIME_SHORT} — слишком частые снимки; повтор с задержкой проходит.
         */
        public boolean isRetryable() {
            return errorCode != null && errorCode == ERROR_INTERVAL_TIME_SHORT;
        }
    }

    /**
     * Делает снимок экрана и сохраняет PNG в {@code targetFile}.
     *
     * <p>Не бросает исключений: любая проблема возвращается как {@link Result#getError()},
     * поэтому воркер не падает, а администратор получает причину в карточке устройства.
     */
    @RequiresApi(api = Build.VERSION_CODES.R)
    public static Result capture(@NonNull final File targetFile) {
        CheckForegroundAppAccessibilityService service =
                CheckForegroundAppAccessibilityService.getInstance();
        if (service == null) {
            return Result.error("Accessibility service is not connected");
        }

        final CountDownLatch latch = new CountDownLatch(1);
        final Result[] holder = new Result[1];

        // displayId = DEFAULT_DISPLAY (0): снимок основного экрана. Отдельный Executor —
        // требование API; запускаем callback прямо в вызывающем потоке, потому что мы уже
        // в фоне (WorkManager) и ждём результат через CountDownLatch.
        service.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, runnable -> runnable.run(),
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(AccessibilityService.ScreenshotResult screenshotResult) {
                        try {
                            holder[0] = saveBitmap(screenshotResult, targetFile);
                        } catch (Exception e) {
                            holder[0] = Result.error("Failed to encode screenshot: " + e.getMessage());
                        } finally {
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        // Код ошибки осмыслен для отладки и не раскрывает содержимое экрана.
                        // Код 3 — rate-limit платформы: помечаем как временный (воркер повторит).
                        holder[0] = Result.error(errorCode,
                                "Screenshot failed (error code " + errorCode + ")");
                        latch.countDown();
                    }
                });

        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                return Result.error("Screenshot timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.error("Screenshot interrupted");
        }

        return holder[0] != null ? holder[0] : Result.error("Screenshot returned no result");
    }

    /** Кодирует снимок в PNG и сохраняет в файл. */
    @RequiresApi(api = Build.VERSION_CODES.R)
    private static Result saveBitmap(AccessibilityService.ScreenshotResult screenshotResult,
                                     File targetFile) throws Exception {
        Bitmap bitmap = null;
        android.hardware.HardwareBuffer buffer = null;
        try {
            buffer = screenshotResult.getHardwareBuffer();
            bitmap = Bitmap.wrapHardwareBuffer(buffer, screenshotResult.getColorSpace());
            if (bitmap == null) {
                return Result.error("Failed to read screenshot buffer");
            }
            try (OutputStream out = new FileOutputStream(targetFile)) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    return Result.error("Failed to encode screenshot");
                }
            }
        } finally {
            // Графический буфер освобождаем сразу: он занимает память GPU-буфера, и держать
            // его до конца работы воркера смысла нет.
            if (bitmap != null) {
                bitmap.recycle();
            }
            if (buffer != null) {
                buffer.close();
            }
        }

        if (!targetFile.exists() || targetFile.length() == 0) {
            return Result.error("Screenshot file is empty");
        }
        return Result.ok(targetFile);
    }
}
