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
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import kz.qurity.mdm.launcher.Const;

/**
 * Сирена режима «Потеряно» (анти-кража, V66): громкий звук тревоги для поиска устройства рядом
 * <b>вместе с миганием фонариком и вибрацией</b>.
 *
 * <p><b>Почему MediaPlayer, а не Ringtone.</b> {@link android.media.Ringtone} играет файл
 * <b>один раз</b> ({@code setLooping(0)}) — «сирена» получалась коротким сигналом и на длинном TTL
 * превращалась в тишину (дефект, найденный владельцем 2026-12-31). {@link MediaPlayer} с
 * {@code setLooping(true)} даёт <b>непрерывный</b> звук до остановки. Поток — {@link AudioManager#STREAM_ALARM}
 * (не глушится беззвучным/вибро-профилем), громкость поднимаем на максимум.
 *
 * <p><b>Фонарик и вибрация.</b> Мигание — {@link CameraManager#setTorchMode} (права не требует),
 * вибрация — {@link Vibrator} (право {@code VIBRATE}). Оба компонента необязательны: их отсутствие
 * лишь пишет {@code WARN} и не мешает звуку.
 *
 * <p><b>Идемпотентность и TTL.</b> Сирена сама останавливается через заданное время
 * ({@link LostModePolicy#sirenDurationSec}); повторный {@link #play} перезапускает все компоненты.
 * Состояние статическое (сирена одна на процесс).
 */
public final class SirenPlayer {

    private static final String TAG = "SirenPlayer";

    /** Период переключения фонарика (мс). */
    private static final long FLASH_PERIOD_MS = 350L;

    /** Хендлер главного потока (создаётся лениво). */
    private static Handler mainHandler;
    /** Активный проигрыватель звука; {@code null}, если тишина. */
    private static MediaPlayer activePlayer;
    /** Runnable авто-остановки и «тик» фонарика. */
    private static Runnable stopRunnable;
    private static Runnable flashRunnable;
    /** Состояние фонарика (переключается по тику). */
    private static boolean torchOn = false;
    /** Идентификатор камеры с фонариком; {@code null}, если не найден/недоступен. */
    private static String torchCameraId;
    private static boolean torchResolved = false;

    private SirenPlayer() {
    }

    /**
     * Запускает сирену (звук + фонарик + вибрация) на {@code durationSec} секунд с авто-остановкой.
     * Повторный вызов перезапускает отсчёт. {@code durationSec <= 0} → длительность по умолчанию.
     */
    public static synchronized void play(Context context, int durationSec) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final int duration = LostModePolicy.sirenDurationSec(durationSec);
        try {
            // Сначала глушим предыдущую — иначе «второй источник» переживёт новую команду.
            stopInternal(appContext);

            boostAlarmVolume(appContext);
            startSound(appContext);
            startFlashlightLoop(appContext);
            startVibration(appContext);

            Handler handler = handler();
            stopRunnable = () -> stopInternal(appContext);
            handler.postDelayed(stopRunnable, duration * 1000L);

            RemoteLogger.log(appContext, Const.LOG_INFO,
                    "Siren started for " + duration + "s (sound+flash+vibrate)");
        } catch (Exception e) {
            Log.w(TAG, "Failed to play siren", e);
            RemoteLogger.log(appContext, Const.LOG_WARN, "Siren failed: " + e.getMessage());
            stopInternal(appContext);
        }
    }

    /** Останавливает сирену (звук/фонарик/вибрация) идемпотентно. */
    public static synchronized void stop(Context context) {
        boolean wasPlaying = activePlayer != null || torchOn;
        stopInternal(context != null ? context.getApplicationContext() : null);
        if (wasPlaying && context != null) {
            RemoteLogger.log(context, Const.LOG_INFO, "Siren stopped");
        }
    }

    /** Активна ли сирена сейчас. */
    public static synchronized boolean isPlaying() {
        return activePlayer != null;
    }

    /** Запускает непрерывный (looping) звук тревоги на канале STREAM_ALARM. */
    private static void startSound(Context context) {
        Uri alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (alarm == null) {
            alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        }
        if (alarm == null) {
            alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        }
        if (alarm == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "Siren: no default alarm sound on device");
            return;
        }
        try {
            MediaPlayer player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setLegacyStreamType(AudioManager.STREAM_ALARM)
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            player.setDataSource(context, alarm);
            player.setLooping(true); // непрерывная сирена (не один короткий сигнал)
            player.setVolume(1f, 1f);
            player.setOnErrorListener((mp, what, extra) -> {
                Log.w(TAG, "MediaPlayer error what=" + what + " extra=" + extra);
                return false;
            });
            player.prepare();
            player.start();
            activePlayer = player;
        } catch (Exception e) {
            Log.w(TAG, "Failed to play siren sound", e);
            RemoteLogger.log(context, Const.LOG_WARN, "Siren sound failed: " + e.getMessage());
        }
    }

    /** Запускает цикл переключения фонарика (мигание). Без фонарика — WARN и выход. */
    private static void startFlashlightLoop(Context context) {
        String cameraId = resolveTorchCamera(context);
        if (cameraId == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "Siren: flashlight not available");
            return;
        }
        torchOn = false;
        flashRunnable = new Runnable() {
            @Override
            public void run() {
                torchOn = !torchOn;
                setTorch(context, cameraId, torchOn);
                handler().postDelayed(this, FLASH_PERIOD_MS);
            }
        };
        handler().post(flashRunnable);
    }

    /** Возвращает id камеры с фонариком (кэшируется). */
    private static String resolveTorchCamera(Context context) {
        if (torchResolved) {
            return torchCameraId;
        }
        torchResolved = true;
        try {
            CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (manager == null) {
                return null;
            }
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics ch = manager.getCameraCharacteristics(id);
                Boolean flash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer lens = ch.get(CameraCharacteristics.LENS_FACING);
                if (flash != null && flash
                        && lens != null && lens == CameraCharacteristics.LENS_FACING_BACK) {
                    torchCameraId = id;
                    return id;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to resolve torch camera", e);
        }
        return null;
    }

    /** Включает/выключает фонарик (безопасно: без права/камеры — тихо игнорируем). */
    private static void setTorch(Context context, String cameraId, boolean on) {
        try {
            CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (manager != null) {
                manager.setTorchMode(cameraId, on);
            }
        } catch (CameraAccessException e) {
            Log.w(TAG, "setTorchMode failed", e);
        } catch (Exception e) {
            // Некоторые прошивки «занимают» фонарик другим приложением — не падаем.
            Log.w(TAG, "setTorchMode error", e);
        }
    }

    /** Запускает повторяющийся вибро-паттерн. Без вибратора/права — тихо без вибрации. */
    private static void startVibration(Context context) {
        try {
            Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            long[] pattern = new long[]{0L, 400L, 200L}; // ждать 0, вибрировать 400, пауза 200
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                VibrationEffect effect = VibrationEffect.createWaveform(pattern, 0); // 0 = повторять
                vibrator.vibrate(effect);
            } else {
                //noinspection deprecation — единственный путь на API 24–25
                vibrator.vibrate(pattern, 0);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to start vibration", e);
        }
    }

    /** Внутренняя остановка без лога (вызывается из обработчиков и из {@link #stop}). */
    private static void stopInternal(Context context) {
        Handler handler = mainHandler;
        try {
            if (stopRunnable != null && handler != null) {
                handler.removeCallbacks(stopRunnable);
            }
            if (flashRunnable != null && handler != null) {
                handler.removeCallbacks(flashRunnable);
            }
        } catch (Exception ignored) {
        }
        stopRunnable = null;
        flashRunnable = null;

        // Фонарик — выключить обязательно (иначе останется гореть).
        if (torchOn && context != null && torchResolved && torchCameraId != null) {
            setTorch(context, torchCameraId, false);
        }
        torchOn = false;

        // Вибрация — снять.
        if (context != null) {
            try {
                Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
                if (vibrator != null) {
                    vibrator.cancel();
                }
            } catch (Exception ignored) {
            }
        }

        // Звук — остановить и освободить.
        try {
            if (activePlayer != null) {
                if (activePlayer.isPlaying()) {
                    activePlayer.stop();
                }
                activePlayer.release();
            }
        } catch (Exception ignored) {
        }
        activePlayer = null;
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

    /** Хендлер главного потока (MediaPlayer/фонарик играют с Looper главного потока). */
    private static Handler handler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }
}
