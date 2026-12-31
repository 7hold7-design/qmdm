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

import android.content.Context;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import kz.qurity.mdm.launcher.Const;

/**
 * Сирена режима «Потеряно» (анти-кража, V66): громкий звук тревоги для поиска устройства рядом.
 *
 * <p><b>Почему Ringtone, а не MediaPlayer.</b> {@link RingtoneManager} даёт системный звук
 * «Будильник/Тревога» без ресурса в APK и без риска «тихого» медиапотока. Громкость поднимаем
 * на максимум канала {@link AudioManager#STREAM_ALARM} — иначе на тихом устройстве сирены не
 * услышат, и вся функция бесполезна.
 *
 * <p><b>Идемпотентность и TTL.</b> Сирена сама останавливается через заданное время
 * ({@link LostModePolicy#sirenDurationSec}); повторный {@link #play} не создаёт второй источник —
 * предыдущий останавливается. Состояние статическое (сирена одна на процесс).
 */
public final class SirenPlayer {

    private static final String TAG = "SirenPlayer";

    /** Хендлер главного потока (создаётся лениво). */
    private static Handler mainHandler;
    /** Активная сирена; {@code null}, если тишина. */
    private static Ringtone activeRingtone;
    /** Runnable авто-остановки. */
    private static Runnable stopRunnable;

    private SirenPlayer() {
    }

    /**
     * Запускает сирену на {@code durationSec} секунд (с авто-остановкой). Повторный вызов
     * перезапускает отсчёт. {@code durationSec <= 0} → длительность по умолчанию.
     */
    public static synchronized void play(Context context, int durationSec) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final int duration = LostModePolicy.sirenDurationSec(durationSec);
        try {
            // Сначала глушим предыдущую — иначе «второй источник» переживёт новую команду.
            stopInternal();

            boostAlarmVolume(appContext);

            Uri alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (alarm == null) {
                alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            }
            if (alarm == null) {
                RemoteLogger.log(appContext, Const.LOG_WARN, "Siren: no default alarm sound on device");
                return;
            }
            Ringtone ringtone = RingtoneManager.getRingtone(appContext, alarm);
            if (ringtone == null) {
                RemoteLogger.log(appContext, Const.LOG_WARN, "Siren: failed to obtain Ringtone");
                return;
            }
            activeRingtone = ringtone;
            ringtone.play();

            Handler handler = handler();
            stopRunnable = () -> stopInternal();
            handler.postDelayed(stopRunnable, duration * 1000L);

            RemoteLogger.log(appContext, Const.LOG_INFO, "Siren started for " + duration + "s");
        } catch (Exception e) {
            Log.w(TAG, "Failed to play siren", e);
            RemoteLogger.log(appContext, Const.LOG_WARN, "Siren failed: " + e.getMessage());
            stopInternal();
        }
    }

    /** Останавливает сирену (идемпотентно). */
    public static synchronized void stop(Context context) {
        boolean wasPlaying = activeRingtone != null;
        stopInternal();
        if (wasPlaying && context != null) {
            RemoteLogger.log(context, Const.LOG_INFO, "Siren stopped");
        }
    }

    /** Активна ли сирена сейчас. */
    public static synchronized boolean isPlaying() {
        return activeRingtone != null;
    }

    /** Внутренняя остановка без лога (вызывается из обработчиков и из {@link #stop}). */
    private static void stopInternal() {
        try {
            if (stopRunnable != null && mainHandler != null) {
                mainHandler.removeCallbacks(stopRunnable);
            }
        } catch (Exception ignored) {
        }
        stopRunnable = null;
        try {
            if (activeRingtone != null) {
                activeRingtone.stop();
            }
        } catch (Exception ignored) {
        }
        activeRingtone = null;
    }

    /** Поднимает громкость канала тревоги на максимум (MODIFY_AUDIO_SETTINGS). */
    private static void boostAlarmVolume(Context context) {
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) {
                return;
            }
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            audio.setStreamVolume(AudioManager.STREAM_ALARM, max, 0);
        } catch (Exception e) {
            // Без права громкость не поднять — сирена всё равно играет (на текущей громкости).
            Log.w(TAG, "Failed to boost alarm volume", e);
        }
    }

    /** Хендлер главного потока (Ringtone.play() требует Looper главного потока). */
    private static Handler handler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }
}
