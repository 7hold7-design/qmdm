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

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SimBindingManager;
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
            // Привязка к ICCID (V55): сравнение с ServerConfig.allowedIccid. Вся логика решения —
            // в SimBindingManager (чистая политика + безопасная деградация: нет привязки / нет
            // ICCID — экран НЕ блокируется, поэтому ложных блокировок на SIM-событии не будет).
            SimBindingManager.enforce(context);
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
}
