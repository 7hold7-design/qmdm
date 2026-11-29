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

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.util.Log;
import android.view.Display;

import androidx.annotation.RequiresApi;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.pro.service.CheckForegroundAppAccessibilityService;

/**
 * Источник кадров через {@code AccessibilityService.takeScreenshot()} (G10).
 *
 * <p><b>Почему именно так, а не {@code MediaProjection}.</b> {@code takeScreenshot} работает
 * <b>тихо</b> (Android 11+), тогда как {@code MediaProjection} требует диалога согласия
 * у экрана, который Device Owner снять не может. Для безлюдного киоска первый вариант —
 * единственный пригодный.
 *
 * <p><b>Конвейер кадра.</b> Снимок приходит как аппаратный буфер (GPU), поэтому его
 * обязательно нужно превратить в обычный {@code Bitmap}, уменьшить и закодировать в JPEG,
 * а буфер — немедленно освободить. Полный PNG-кадр (0.5–2 МБ) через сеть не пойдёт:
 * по замеру 480p JPEG q60 даёт 25–37 КБ, то есть ~0.6–0.9 Мбит/с при 3 fps.
 *
 * <p><b>Отказы — это норма.</b> Платформа отклоняет слишком частые снимки
 * ({@code errorCode=3}); поэтому {@link #capture()} возвращает {@code null} в этом случае,
 * и это не должно закрывать сессию.
 */
@RequiresApi(api = Build.VERSION_CODES.R)
public final class AccessibilityFrameSource implements FrameSource {

    /** Ожидание callback: снимок либо есть, либо нет — ждать дольше смысла. */
    private static final long TIMEOUT_SECONDS = 5;

    /**
     * Целевая максимальная <b>длинная сторона</b> кадра (техдолг №38).
     *
     * <p>Именно длинная сторона, а не ширина: при ограничении только ширины портретный экран
     * (854×1850) давал кадр ~101 КБ вместо ~26 КБ ландшафтного 480p — в ~3.9 раза больше
     * пикселей, и фактическая частота падала до ~2 fps (замер боевого прогона).
     */
    private final int maxLongSide;

    public AccessibilityFrameSource(int maxLongSide) {
        this.maxLongSide = maxLongSide;
    }

    @Override
    public boolean isReady() {
        // Снимать можно только при подключённом accessibility-сервисе: без него
        // takeScreenshot технически недоступен, и сессия бессмысленна.
        return CheckForegroundAppAccessibilityService.getInstance() != null;
    }

    /**
     * Уменьшает кадр пропорционально так, чтобы его <b>длинная сторона</b> не превышала предел.
     *
     * <p><b>Почему по длинной стороне (техдолг №38).</b> Ограничение по ширине не ограничивало
     * площадь кадра: портретный снимок 1080×2400 при {@code maxWidth = 854} уменьшался до
     * 854×1899 — почти в 4 раза больше пикселей, чем у ландшафтного 854×480. Кадр вырастал до
     * ~101 КБ, а фактическая частота — падала. Здесь сравниваются обе стороны и масштабируется
     * по большей, поэтому кадр ограничен по площади независимо от ориентации экрана.
     *
     * <p>Если кадр уже меньше предела по обеим сторонам, возвращается копия: менять размер
     * «на месте» нельзя — исходный bitmap принадлежит аппаратному буферу.
     */
    private static Bitmap downscale(Bitmap source, int maxLongSide) {
        int w = source.getWidth();
        int h = source.getHeight();
        int longSide = Math.max(w, h);
        if (longSide <= maxLongSide) {
            return source.copy(Bitmap.Config.ARGB_8888, false);
        }
        float ratio = (float) maxLongSide / (float) longSide;
        int targetW = Math.max(1, Math.round(w * ratio));
        int targetH = Math.max(1, Math.round(h * ratio));
        return Bitmap.createScaledBitmap(source, targetW, targetH, true);
    }

    @Override
    public Frame capture() {
        AccessibilityService service = CheckForegroundAppAccessibilityService.getInstance();
        if (service == null) {
            return null;
        }

        final CountDownLatch latch = new CountDownLatch(1);
        final Frame[] holder = new Frame[1];

        // displayId = DEFAULT_DISPLAY: снимок основного экрана. Отдельный Executor —
        // требование API; callback выполняем прямо в нём, потому что мы уже в фоне.
        service.takeScreenshot(Display.DEFAULT_DISPLAY, Runnable::run,
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(AccessibilityService.ScreenshotResult result) {
                        Bitmap source = null;
                        HardwareBuffer buffer = null;
                        Bitmap scaled = null;
                        try {
                            buffer = result.getHardwareBuffer();
                            source = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                            if (source == null) {
                                return;
                            }
                            scaled = downscale(source, maxLongSide);
                            ByteArrayOutputStream out = new ByteArrayOutputStream();
                            scaled.compress(Bitmap.CompressFormat.JPEG,
                                    RemoteControlPolicy.JPEG_QUALITY, out);
                            holder[0] = new Frame(out.toByteArray(),
                                    scaled.getWidth(), scaled.getHeight());
                        } catch (Throwable t) {
                            // Ошибка кодирования = кадр пропущен (сессия продолжается).
                            Log.w(Const.LOG_TAG, "RemoteControl: encode failed: " + t.getMessage());
                        } finally {
                            if (scaled != null) {
                                scaled.recycle();
                            }
                            if (source != null) {
                                source.recycle();
                            }
                            if (buffer != null) {
                                buffer.close();
                            }
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        // errorCode=3 — «слишком часто»: это backpressure, а не сбой сессии.
                        // Уровень DEBUG: при 3 fps такие отказы штатны и не должны забивать лог.
                        Log.d(Const.LOG_TAG, "RemoteControl: capture skipped, errorCode=" + errorCode);
                        latch.countDown();
                    }
                });

        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                Log.w(Const.LOG_TAG, "RemoteControl: capture timed out");
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        return holder[0];
    }
}
