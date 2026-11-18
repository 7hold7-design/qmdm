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

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.util.RemoteLogger;

/**
 * Фиксирует выключение устройства в удалённом логе.
 *
 * <p><b>Важно:</b> любое необработанное исключение из {@code onReceive()} роняет процесс,
 * а его перехватывает default-uncaught-обработчик {@code MainActivity} и вызывает
 * {@code System.exit(0)} — лаунчер перезапускается. Поэтому тело обёрнуто в {@code try/catch},
 * а {@code intent} считается недоверенным (может быть {@code null}).
 */
public class ShutdownReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context context, final Intent intent) {
        try {
            RemoteLogger.log(context, Const.LOG_INFO, "Shutting down the device");
        } catch (Throwable e) {
            // Логирование при выключении не должно ронять процесс.
            android.util.Log.w(Const.LOG_TAG, "ShutdownReceiver failed", e);
        }
    }
}
