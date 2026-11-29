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
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.RequiresApi;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.pro.service.CheckForegroundAppAccessibilityService;

/**
 * Инъекция жестов и текста через accessibility-сервис (G10).
 *
 * <p><b>Главный урок спайка: код возврата не доказывает доставку.</b> На замере
 * {@code dispatchGesture()} вернул {@code true}, но callback <b>не пришёл вообще</b> —
 * жест не был выполнен (атрибут {@code canPerformGestures} отсутствовал). Поэтому
 * результат определяется <b>только по {@code GestureResultCallback}</b>
 * ({@code onCompleted}/{@code onCancelled}) с таймаутом. Наивная проверка
 * «{@code if (dispatchGesture(...)) ok}» дала бы ложное «работает».
 *
 * <p><b>Почему {@code dispatchGesture}, а не {@code INJECT_EVENTS}.</b>
 * {@code INJECT_EVENTS} имеет protection level {@code signature|privileged}: обычному
 * приложению он не выдаётся, и {@code pm grant} не помогает.
 *
 * <p><b>Текст — отдельный путь.</b> {@code dispatchGesture} текст не вводит: он нажимает,
 * но не печатает. Текст ставится через {@code ACTION_SET_TEXT} по узлу в фокусе. Содержимое
 * поля <b>никогда не логируется</b> ({@code 04-security-mdm.md} §1.2).
 */
@RequiresApi(api = Build.VERSION_CODES.N)
public final class AccessibilityInputSink implements InputSink {

    /** Ожидание callback жеста: если он не пришёл — жест НЕ выполнен. */
    private static final long GESTURE_TIMEOUT_SECONDS = 3;

    /** Длительность тапа: слишком короткий штрих система может не распознать как касание. */
    private static final long TAP_DURATION_MS = 50;

    @Override
    public boolean isReady() {
        return CheckForegroundAppAccessibilityService.getInstance() != null;
    }

    @Override
    public boolean tap(float x, float y) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, TAP_DURATION_MS);
        return dispatch(stroke);
    }

    @Override
    public boolean swipe(float x1, float y1, float x2, float y2, long durationMs) {
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        // Одна StrokeDescription с прямой — это именно свайп. Для «перетаскивания» с
        // продолжением жеста нужен willContinue=true и continueStroke(): короткий штрих
        // дал бы только тап-жест, и перетаскивание не заработало бы.
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, Math.max(50L, durationMs));
        return dispatch(stroke);
    }

    /**
     * Выполняет жест и ждёт подтверждения.
     *
     * <p>Возвращается {@code true} <b>только</b> при {@code onCompleted}: код возврата
     * {@code dispatchGesture} означает лишь «запрос принят».
     */
    private boolean dispatch(GestureDescription.StrokeDescription stroke) {
        AccessibilityService service = CheckForegroundAppAccessibilityService.getInstance();
        if (service == null) {
            return false;
        }

        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] completed = {false};

        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();

        try {
            boolean dispatched = service.dispatchGesture(gesture,
                    new AccessibilityService.GestureResultCallback() {
                        @Override
                        public void onCompleted(GestureDescription gestureDescription) {
                            completed[0] = true;
                            latch.countDown();
                        }

                        @Override
                        public void onCancelled(GestureDescription gestureDescription) {
                            completed[0] = false;
                            latch.countDown();
                        }
                    }, null);

            if (!dispatched) {
                // Даже «не принят» — не выполняем ожидание впустую.
                return false;
            }
            if (!latch.await(GESTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                // Callback не пришёл: жест НЕ подтверждён (так и проявился отсутствующий
                // canPerformGestures на спайке). Считать это успехом нельзя.
                Log.w(Const.LOG_TAG, "RemoteControl: gesture not confirmed (no callback)");
                return false;
            }
            return completed[0];
        } catch (Throwable t) {
            Log.w(Const.LOG_TAG, "RemoteControl: gesture failed: " + t.getMessage());
            return false;
        }
    }

    @Override
    public boolean globalAction(int action) {
        AccessibilityService service = CheckForegroundAppAccessibilityService.getInstance();
        if (service == null) {
            return false;
        }
        // Логические константы интерфейса переводим в платформенные ЗДЕСЬ: чистая логика
        // сессии не должна знать про Android-константы (иначе её не проверить тестом).
        int platformAction;
        switch (action) {
            case ACTION_BACK:
                platformAction = AccessibilityService.GLOBAL_ACTION_BACK;
                break;
            case ACTION_HOME:
                platformAction = AccessibilityService.GLOBAL_ACTION_HOME;
                break;
            case ACTION_RECENTS:
                platformAction = AccessibilityService.GLOBAL_ACTION_RECENTS;
                break;
            case ACTION_NOTIFICATIONS:
                platformAction = AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS;
                break;
            default:
                return false;
        }
        try {
            return service.performGlobalAction(platformAction);
        } catch (Throwable t) {
            Log.w(Const.LOG_TAG, "RemoteControl: global action failed: " + t.getMessage());
            return false;
        }
    }

    @Override
    public boolean setText(String text) {
        AccessibilityService service = CheckForegroundAppAccessibilityService.getInstance();
        if (service == null) {
            return false;
        }
        AccessibilityNodeInfo focused = null;
        try {
            focused = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (focused == null) {
                // Поля в фокусе нет: подставлять текст «в никуда» нельзя.
                return false;
            }
            Bundle args = new Bundle();
            // ВАЖНО: значение только передаётся системе. В логи оно не попадает никогда.
            args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    text == null ? "" : text);
            return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        } catch (Throwable t) {
            // В сообщении нет текста — только тип ошибки.
            Log.w(Const.LOG_TAG, "RemoteControl: setText failed: " + t.getClass().getSimpleName());
            return false;
        } finally {
            if (focused != null) {
                focused.recycle();
            }
        }
    }
}
