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

package kz.qurity.mdm.launcher.helper;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.ui.LockActivity;
import kz.qurity.mdm.launcher.util.DeviceInfoProvider;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.SimBindingPolicy;

/**
 * Привязка устройства к ICCID (per-device SIM-блокировка, V55).
 *
 * <p>Решение принимает <b>чистая</b> {@link SimBindingPolicy} (покрыта JVM-тестами): здесь —
 * только Android-часть (чтение ICCID, старт экрана блокировки/снятие). Значение привязки берётся
 * из {@link ServerConfig#getAllowedIccid()} (сервер отдаёт его per-device), поэтому политику
 * можно менять из панели без обновления приложения.
 *
 * <p>Точки вызова: {@code SimChangedReceiver} (событие {@code SIM_STATE_CHANGED}) и
 * {@link ConfigUpdater#applySimBindingPolicy()} (каждая синхронизация конфигурации) — так
 * привязка вступает в силу и без смены SIM (например, сразу после назначения в панели).
 *
 * <p><b>Безопасная деградация:</b> нет привязки или ICCID не читается — экран НЕ блокируется
 * (см. {@link SimBindingPolicy}); полный ICCID в лог не выводится
 * (`.clinerules/04-security-mdm.md` §1.2).
 */
public final class SimBindingManager {

    /** Показывали ли мы уже SIM-экран: {@code LockActivity} объявлена {@code singleTop},
     * но повторные {@code startActivity} на каждом sync привели бы к миганию. */
    private static volatile boolean simLockShown = false;

    private SimBindingManager() {
    }

    /** Оценивает привязку к ICCID и блокирует/снимает экран по решению политики. */
    public static void enforce(Context context) {
        if (context == null) {
            return;
        }
        try {
            ServerConfig config = SettingsHelper.getInstance(context).getConfig();
            String allowed = config != null ? config.getAllowedIccid() : null;

            // Политика ВЫКЛЮЧЕНА (привязки нет): снимаем ранее показанный SIM-экран, чтобы
            // устройство не осталось заблокированным после удаления привязки в панели
            // (у SIM-экрана нет кнопки «разблокировать»).
            if (allowed == null || allowed.trim().isEmpty()) {
                dismiss(context);
                return;
            }

            String iccid0 = safeIccid(context, 0);
            String iccid1 = safeIccid(context, 1);
            if (iccid0 == null && iccid1 == null) {
                // Фолбэк: основной ICCID через getSimSerialNumber (API без SubscriptionManager).
                iccid0 = safeIccidPrimary(context);
            }

            SimBindingPolicy.Decision decision = SimBindingPolicy.decide(allowed, iccid0, iccid1);
            if (decision == SimBindingPolicy.Decision.LOCK) {
                lock(context);
            } else if (decision == SimBindingPolicy.Decision.ALLOWED) {
                dismiss(context);
            }
            // NO_ACTION — привязка задана, но ICCID недоступен: не блокируем и не снимаем
            // (сохраняем текущее состояние — это не «разрешение» и не «нарушение»).
        } catch (Throwable e) {
            // Не роняем процесс: сбой проверки не должен перезапускать лаунчер.
            RemoteLogger.log(context, Const.LOG_WARN,
                    "SIM binding: check failed: " + e.getMessage());
        }
    }

    private static void lock(Context context) {
        if (simLockShown) {
            return;
        }
        RemoteLogger.log(context, Const.LOG_WARN,
                "SIM binding: foreign SIM detected, locking the device");
        try {
            new ProUtils().LockScreen(context);
            simLockShown = true;
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "SIM binding: failed to lock the screen: " + e.getMessage());
        }
    }

    private static void dismiss(Context context) {
        try {
            LocalBroadcastManager.getInstance(context)
                    .sendBroadcast(new Intent(LockActivity.ACTION_CLOSE_SIM_LOCK));
            if (simLockShown) {
                simLockShown = false;
                RemoteLogger.log(context, Const.LOG_INFO,
                        "SIM binding: allowed SIM, SIM lock dismissed");
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "SIM binding: failed to dismiss SIM lock: " + e.getMessage());
        }
    }

    private static String safeIccid(Context context, int slot) {
        try {
            return DeviceInfoProvider.getIccid(context, slot);
        } catch (Exception e) {
            return null;
        }
    }

    private static String safeIccidPrimary(Context context) {
        try {
            return DeviceInfoProvider.getIccid(context);
        } catch (Exception e) {
            return null;
        }
    }
}
