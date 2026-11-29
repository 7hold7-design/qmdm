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

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.service.RemoteControlService;

/**
 * Точка входа в сессию удалённого управления (G10).
 *
 * <p><b>Зачем отдельный класс.</b> Нужен один безопасный способ запустить/остановить
 * сессию: push-команда и уведомление обращаются именно сюда, и здесь сосредоточены
 * проверки «можно ли вообще». Иначе проверка «Android < 11 — не запускаем» повторилась бы
 * в каждом вызывающем месте, и где-нибудь её забыли бы.
 *
 * <p>Полностью намерений не привязываемся к «push»: старт сессии возможен и из других
 * мест (например, от нажатия пользователя), но всегда — через этот вход.
 */
public final class RemoteControlStarter {

    /** Действие «начать сессию». */
    public static final String ACTION_START = "kz.qurity.mdm.remote.START";

    /** Действие «остановить сессию» (в т.ч. по тапу в уведомлении). */
    public static final String ACTION_STOP = "kz.qurity.mdm.remote.STOP";

    private RemoteControlStarter() {
        // утилитный класс
    }

    /**
     * Запускает сессию удалённого управления.
     *
     * <p>На API ниже 30 тихого снимка экрана нет, поэтому сервис даже не поднимается:
     * запуск привёл бы к появлению уведомления-индикатора без возможности что-либо показать.
     */
    public static void start(Context context) {
        if (context == null) {
            return;
        }
        if (!RemoteControlPolicy.isSupported(Build.VERSION.SDK_INT)) {
            Log.w(Const.LOG_TAG, "Remote control: unsupported Android version ("
                    + Build.VERSION.SDK_INT + "), ignoring start request");
            return;
        }
        try {
            Intent intent = new Intent(context, RemoteControlService.class);
            intent.setAction(ACTION_START);
            // startForegroundService появился в API 26; на более старых системах тот же
            // результат даёт обычный startService (там обязательного требования «показать
            // уведомление в течение 5 секунд» нет — сервис показывает его сам).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
            Log.i(Const.LOG_TAG, "Remote control: session start requested");
        } catch (Exception e) {
            // На некоторых прошивках запуск foreground-сервиса из фона может быть отклонён —
            // это не должно ронять приложение.
            Log.w(Const.LOG_TAG, "Remote control: failed to start service: " + e.getMessage());
        }
    }

    /**
     * Останавливает сессию.
     *
     * <p>Идемпотентно: если сессии нет, ничего не происходит (команда остановки может
     * прийти дважды — например, администратор нажал «стоп» и истёк срок).
     */
    public static void stop(Context context) {
        if (context == null) {
            return;
        }
        try {
            Intent intent = new Intent(context, RemoteControlService.class);
            intent.setAction(ACTION_STOP);
            context.startService(intent);
            Log.i(Const.LOG_TAG, "Remote control: session stop requested");
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Remote control: failed to request stop: " + e.getMessage());
        }
    }
}
