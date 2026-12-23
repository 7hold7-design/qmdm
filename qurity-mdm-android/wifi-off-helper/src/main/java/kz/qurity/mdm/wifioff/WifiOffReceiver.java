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

package kz.qurity.mdm.wifioff;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.util.Log;

/**
 * Микропомощник «Wi-Fi off»: принимает команду лаунчера и переключает <b>радио</b> Wi-Fi.
 *
 * <p><b>Зачем отдельное приложение.</b> Платформа отвергает {@code WifiManager.setWifiEnabled}
 * для приложений с {@code targetSdk >= 29} — в том числе для Device Owner (замер на
 * {@code RF8NA0A7SPB}, Android 10: {@code WifiService: setWifiEnabled not allowed for uid=…}).
 * У этого APK {@code targetSdk 28}, поэтому поведение платформы «как до Android 10» и вызов
 * <b>принимается</b>. Спецификация — {@code memory-bank/plan-wifi-off-helper-apk.md},
 * решение — {@code memory-bank/adr-027-wifi-off-helper-apk.md}.
 *
 * <p><b>Почему приёмник (BroadcastReceiver), а не Service</b> (дефект, найденный прогоном на
 * устройстве 2026-12-23). Первая версия была {@code Service} со {@code startService} — Android 8+
 * запрещает фоновый старт сервиса, и вызов из лаунчера (он в этот момент в фоне) падал:
 * <pre>
 * W ActivityManager: Background start not allowed: service Intent { act=…SET_STATE
 *   cmp=kz.qurity.mdm.wifioff/.WifiOffService } … uid=10235 pkg=kz.qurity.mdm.launcher startFg?=false
 * </pre>
 * Явный broadcast этой платформенной блокировке не подвержен. Работа приёмника короткая
 * (вызов и ответ), поэтому {@code goAsync()} не нужен.
 *
 * <p><b>Ответа нет — и это осознанно</b> (дефект 3, найден прогоном на устройстве 2026-12-23).
 * Первая версия отвечала вызывающему через {@code ResultReceiver}, но передать класс своего
 * приложения в чужой процесс нельзя: помощник падал с
 * {@code BadParcelableException: ClassNotFoundException when unmarshalling: <обфусцированный класс>}
 * (после обфускации R8 имя класса лаунчера получателю неизвестно). Контракт стал односторонним:
 * приёмник выполняет команду и пишет факт в свой журнал, а факт изменения состояния проверяет
 * вызывающий <b>чтением</b> {@code WifiManager.isWifiEnabled} — «принял вызов» ≠ «состояние изменилось».
 *
 * <p><b>Доступ.</b> Компонент {@code exported}, но защищён разрешением
 * {@code kz.qurity.mdm.permission.WIFI_CONTROL} уровня {@code signature}: команду может подать
 * только приложение, подписанное ключом лаунчера, и только если оно объявило у себя это
 * разрешение. Посторонний вызов платформа отклоняет (найденный дефект: без объявления
 * разрешения у вызывающего — {@code Permission Denial}).
 *
 * <p><b>Безопасность и приватность.</b> Нет {@code INTERNET}, нет активностей, нет файлов;
 * значения Wi-Fi (SSID, пароли) не читаются и не логируются ({@code 04-security-mdm.md} §1.2) —
 * в журнал идут только состояние, факт и код ошибки. Логирование локальное
 * ({@code android.util.Log}): у помощника по определению нет сети, {@code RemoteLogger}
 * неприменим.
 */
public final class WifiOffReceiver extends BroadcastReceiver {

    /** Действие команды; иные действия отклоняются (защита от «мусорных» вызовов). */
    public static final String ACTION_SET_STATE = "kz.qurity.mdm.wifioff.action.SET_STATE";
    /** Extra запроса: {@link #STATE_ENABLE} | {@link #STATE_DISABLE}. */
    public static final String EXTRA_STATE = "state";

    public static final String STATE_ENABLE = "enable";
    public static final String STATE_DISABLE = "disable";

    static final String ERROR_BAD_STATE = "bad_state";
    static final String ERROR_SECURITY = "security";
    static final String ERROR_FAILED = "failed";

    private static final String TAG = "QmdmWifiOff";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_SET_STATE.equals(intent.getAction())) {
            // Защита от «мусорных» рассылок: реагируем только на свой action.
            Log.w(TAG, "ignored: unexpected action");
            return;
        }
        String state = intent.getStringExtra(EXTRA_STATE);
        String error = applyState(context, state);
        Log.i(TAG, "state=" + state + " ok=" + (error == null) + " error=" + error
                + " apiLevel=" + Build.VERSION.SDK_INT);
    }

    /**
     * Переключает радио.
     *
     * @return {@code null} при успехе (вызов принят платформой или состояние уже нужное),
     *         иначе код ошибки
     */
    private String applyState(Context context, String state) {
        if (!STATE_ENABLE.equals(state) && !STATE_DISABLE.equals(state)) {
            return ERROR_BAD_STATE;
        }
        boolean wantEnabled = STATE_ENABLE.equals(state);
        try {
            WifiManager wifiManager = (WifiManager)
                    context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifiManager == null) {
                return ERROR_FAILED;
            }
            if (wifiManager.isWifiEnabled() == wantEnabled) {
                // Идемпотентность: радио уже в нужном состоянии — команда выполнена.
                return null;
            }
            return wifiManager.setWifiEnabled(wantEnabled) ? null : ERROR_FAILED;
        } catch (SecurityException e) {
            Log.w(TAG, "state=" + state + " denied by platform (SecurityException)");
            return ERROR_SECURITY;
        } catch (Exception e) {
            Log.w(TAG, "state=" + state + " failed (" + e.getClass().getSimpleName() + ")");
            return ERROR_FAILED;
        }
    }
}
