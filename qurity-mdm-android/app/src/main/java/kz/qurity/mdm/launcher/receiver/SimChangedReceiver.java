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

package kz.qurity.mdm.launcher.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.TelephonyManager;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.Const;


import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.ui.LockActivity;
import kz.qurity.mdm.launcher.util.DeviceInfoProvider;
import kz.qurity.mdm.launcher.util.RemoteLogger;

/**
 * Обработчик {@code android.intent.action.SIM_STATE_CHANGED}.
 *
 * <p><b>Важно:</b> любое необработанное исключение из {@code onReceive()} приводит к падению
 * всего процесса, а его ловит default-uncaught-обработчик {@link kz.qurity.mdm.launcher.ui.MainActivity}
 * и вызывает {@code System.exit(0)} — лаунчер перезапускается. Поэтому весь код здесь обязан
 * быть «неубиваемым»: данные от системы (extras) и телеметрии могут быть {@code null}.
 */
public class SimChangedReceiver extends BroadcastReceiver {

    /** Префикс ICCID «тестовых»/разрешённых SIM-карт: при иной карте блокируем экран. */
    private static final String ALLOWED_ICCID_PREFIX = "89401030000000";

    /**
     * Действие системного события смены состояния SIM.
     *
     * <p>Публичной константы в SDK <b>нет</b> (в {@code TelephonyManager} её не существует,
     * есть только {@code EXTRA_STATE}), поэтому строка задана явно — она обязана совпадать
     * с {@code intent-filter} в {@code AndroidManifest.xml}.
     */
    private static final String ACTION_SIM_STATE_CHANGED = "android.intent.action.SIM_STATE_CHANGED";

    @Override
    public void onReceive(final Context context, final Intent intent) {
        try {
            // Ресивер объявлен exported=true (иначе система не доставит широковещательное
            // событие смены SIM: отправитель — другой UID). Экспорт означает, что событие
            // технически может прислать и стороннее приложение, поэтому реагируем только на
            // ожидаемое действие, а не на любой интент с подходящими extras (MobSF:
            // «Broadcast Receiver is not Protected»).
            if (intent != null && !ACTION_SIM_STATE_CHANGED.equals(intent.getAction())) {
                RemoteLogger.log(context, Const.LOG_DEBUG,
                        "SimChangedReceiver: ignored unexpected action " + intent.getAction());
                return;
            }
            handleSimStateChanged(context, intent);
        } catch (Throwable e) {
            // Ресивер не должен ронять процесс: исключение здесь = перезапуск лаунчера.
            RemoteLogger.log(context, Const.LOG_WARN,
                    "SimChangedReceiver: unexpected error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void handleSimStateChanged(final Context context, final Intent intent) {
        // SIM card changed, log the new IMSI and number
        String phoneNumber = null;
        try {
            phoneNumber = DeviceInfoProvider.getPhoneNumber(context);
        } catch (Exception e) {
            // нет разрешения/нет слота — не критично
        }

        // Данные приходят в extras под ключом "ss"; сам extras может отсутствовать.
        String simState = null;
        if (intent != null && intent.getExtras() != null) {
            simState = intent.getExtras().getString("ss");
        }
        if (simState == null) {
            // Например, SIM_STATE_CHANGED без extras (наблюдалось на Samsung).
            simState = intent != null ? intent.getStringExtra(TelephonyManager.EXTRA_STATE) : null;
        }
        if (simState == null) {
            RemoteLogger.log(context, Const.LOG_DEBUG, "SIM state changed, state is not provided");
            return;
        }
        simState = simState.trim().toUpperCase();

        String message = null;
        if ("LOADED".equals(simState)) {
            message = "SIM card loaded";
            // getIccid() может вернуть null: нет активной подписки, слот пуст, нет разрешения
            // READ_PHONE_STATE / READ_PRIVILEGED_PHONE_STATE. Раньше вызов contains() на null
            // приводил к NPE и падению процесса.
            String iccid0 = safeIccid(context, 0);
            String iccid1 = safeIccid(context, 1);
            if (iccid0 == null && iccid1 == null) {
                // ICCID недоступен: достоверно проверить карту нельзя — экран НЕ блокируем,
                // иначе получим ложную блокировку на каждом SIM-событии.
                RemoteLogger.log(context, Const.LOG_WARN,
                        "SIM state LOADED but ICCID is unavailable, skipping SIM check");
            } else if (!((iccid0 != null && iccid0.contains(ALLOWED_ICCID_PREFIX))
                    || (iccid1 != null && iccid1.contains(ALLOWED_ICCID_PREFIX)))) {
                // Карта читается, но не входит в список разрешённых — блокируем.
                RemoteLogger.log(context, Const.LOG_WARN,
                        "SIM card is not recognized, locking the device");
                try {
                    new ProUtils().LockScreen(context);
                } catch (Exception e) {
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "Failed to lock the screen on SIM change: " + e.getMessage());
                }
            } else {
                // Разрешённая SIM вернулась — снимаем ранее показанный SIM-экран.
                // Кнопки UNLOCK на экране блокировки больше нет, поэтому это единственный
                // автоматический путь выхода из SIM-блокировки (не «забриковываем» устройство).
                dismissSimLock(context);
            }
            if (phoneNumber != null && phoneNumber.length() > 0) {
                message += ". New phone number: " + phoneNumber;
            }
        } else if ("ABSENT".equals(simState)) {
            message = "SIM card removed";
        }

        if (message != null) {
            RemoteLogger.log(context, Const.LOG_INFO, message);
        }
    }

    /**
     * Закрывает экран блокировки, если он был показан именно из-за SIM-события.
     *
     * <p>Сигнал идёт через {@link LocalBroadcastManager} (тот же процесс, что и
     * {@code LockActivity}): экран блокировки пропускает закрытие только при
     * {@code lockReason == "sim"} и не снимает admin-блокировку
     * ({@code configurations.lock}). Если экран не показан — сигнал просто игнорируется.
     */
    private static void dismissSimLock(final Context context) {
        try {
            LocalBroadcastManager.getInstance(context)
                    .sendBroadcast(new Intent(LockActivity.ACTION_CLOSE_SIM_LOCK));
            RemoteLogger.log(context, Const.LOG_INFO, "Allowed SIM detected, dismissing SIM lock screen");
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Failed to dismiss SIM lock screen: " + e.getMessage());
        }
    }

    /** Безопасное чтение ICCID: исключение/`null` не должны ронять процесс. */
    private static String safeIccid(final Context context, final int slot) {
        try {
            return DeviceInfoProvider.getIccid(context, slot);
        } catch (Exception e) {
            return null;
        }
    }
}
