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

package kz.qurity.mdm.launcher.receiver;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.core.content.ContextCompat;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.util.BluetoothPairingPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

/**
 * Авто-подтверждение запроса сопряжения Bluetooth — только для устройств из allowlist (V43).
 *
 * <p><b>Проблема.</b> {@code createBond()} доходит до {@code BOND_BONDING}, но в киоске
 * подтвердить системный диалог сопряжения некому, и бонд откатывается в {@code BOND_NONE}
 * (найдено прогоном на устройстве, 2026-12-07). Система присылает ordered broadcast
 * {@code ACTION_PAIRING_REQUEST}, на который можно ответить программно
 * ({@code setPairingConfirmation(true)}; {@code setPasskey/setPin} — привилегированные, недоступны).
 *
 * <p><b>Безопасность (обязательно к соблюдению).</b>
 * <ol>
 *   <li>Подтверждаем <b>только</b> при включённой политике и <b>только</b> MAC из allowlist
 *       (решение — {@link BluetoothPairingPolicy#decide}); иначе не вмешиваемся.</li>
 *   <li>Broadcast защищённый (системный): стороннее приложение его не подделает. Приёмник
 *       регистрируется <b>динамически</b> как {@code RECEIVER_NOT_EXPORTED}.</li>
 *   <li>Extras недоверенные — {@code null}-safe; исключение в {@code onReceive()} недопустимо
 *       (упадёт процесс и лаунчер перезапустится, см. {@code SimChangedReceiver}).</li>
 *   <li>Полный MAC в журнал не пишем — только маску ({@link BluetoothPairingPolicy#maskMac}).</li>
 * </ol>
 *
 * <p><b>Ограничения.</b> {@code ACTION_PAIRING_REQUEST} на части прошивок (в т.ч. Samsung) доходит
 * до сторонних приложений не всегда, а {@code abortBroadcast()} для защищённого broadcast может
 * игнорироваться системой — в этих случаях сработает только {@code setPairingConfirmation(true)}
 * (или потребуется ручное подтверждение). Проверять прогоном на живом устройстве.
 */
public class BluetoothPairingReceiver extends BroadcastReceiver {

    /**
     * Действие системного запроса сопряжения. Публичной константы в SDK нет
     * ({@code BluetoothDevice.ACTION_PAIRING_REQUEST} доступна как String), строка задана явно.
     */
    private static final String ACTION_PAIRING_REQUEST =
            "android.bluetooth.device.action.PAIRING_REQUEST";

    /**
     * Варианты сопряжения, подтверждаемые «галочкой» (Just Works).
     * <b>Внимание:</b> константы {@code BluetoothDevice.PAIRING_VARIANT_*} в публичный SDK не входят
     * ({@code @hide} в AOSP), поэтому значения заданы локально и обязаны совпадать с системными.
     */
    private static final int PAIRING_VARIANT_CONSENT = 3;

    /** OOB consent (тот же смысл «подтвердить вручную/галочкой»). */
    private static final int PAIRING_VARIANT_OOB_CONSENT = 6;

    /**
     * «Numeric comparison» (passkey confirmation): локально показывается 6-значный код,
     * пользователь подтверждает. Авто-подтверждение — стандартная практика киосков
     * (иначе сопряжение не завершить без человека); безопасно, так как адресат ограничен allowlist.
     */
    private static final int PAIRING_VARIANT_PASSKEY_CONFIRMATION = 2;

    /** Единственный зарегистрированный экземпляр (состояние процесса). */
    private static BluetoothPairingReceiver instance;

    /** Текущий allowlist (обновляется при каждой синхронизации конфигурации). */
    private static volatile String allowlist;

    private BluetoothPairingReceiver() {
    }

    /**
     * Регистрирует приёмник (идемпотентно) с указанным allowlist. Вызывать только при
     * включённой политике ({@code enforce=true}).
     */
    public static synchronized void enable(Context context, String allowlistRaw) {
        if (context == null) {
            return;
        }
        allowlist = allowlistRaw;
        if (instance != null) {
            return;
        }
        try {
            Context app = context.getApplicationContext();
            IntentFilter filter = new IntentFilter(ACTION_PAIRING_REQUEST);
            filter.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY);
            BluetoothPairingReceiver receiver = new BluetoothPairingReceiver();
            // ВАЖНО: регистрируем RECEIVER_EXPORTED, а не NOT_EXPORTED.
            // ACTION_PAIRING_REQUEST — защищённый системный broadcast: отправить его может
            // только платформа (стороннее приложение — нет), поэтому спуфинг невозможен и без
            // ограничения отправителя. А NOT_EXPORTED на API < 33 AndroidX реализует через
            // СОБСТВЕННОЕ signature-разрешение, которого у системы нет — broadcast UID 1000
            // до приёмника не доходил (проверено на RF8N90KMN9J, 2026-12-07: диалог сопряжения
            // показала система, в логе приёмника — пусто).
            ContextCompat.registerReceiver(app, receiver, filter,
                    ContextCompat.RECEIVER_EXPORTED);
            instance = receiver;
            RemoteLogger.log(context, Const.LOG_INFO,
                    "Bluetooth allowlist: pairing auto-confirm receiver enabled");
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Bluetooth allowlist: failed to register pairing receiver: " + e.getMessage());
        }
    }

    /** Снимает приёмник (при отключении политики). */
    public static synchronized void disable(Context context) {
        allowlist = null;
        if (instance == null || context == null) {
            return;
        }
        try {
            context.getApplicationContext().unregisterReceiver(instance);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Bluetooth allowlist: failed to unregister pairing receiver: " + e.getMessage());
        }
        instance = null;
    }

    @Override
    public void onReceive(final Context context, final Intent intent) {
        try {
            if (context == null || intent == null
                    || !ACTION_PAIRING_REQUEST.equals(intent.getAction())) {
                return;
            }
            // Политика применяется только у Device Owner (см. BluetoothPolicyManager).
            if (!Utils.isDeviceOwner(context)) {
                return;
            }
            BluetoothDevice device = extractDevice(intent);
            if (device == null) {
                return;
            }
            String mac = safeAddress(device);
            int variant = pairingVariant(intent);
            boolean confirmable = isConfirmableVariant(variant);
            BluetoothPairingPolicy.Decision decision =
                    BluetoothPairingPolicy.decide(true, mac, allowlist, confirmable);

            switch (decision) {
                case CONFIRM:
                    if (confirmPairing(device)) {
                        tryAbortBroadcast();
                        RemoteLogger.log(context, Const.LOG_INFO,
                                "Bluetooth allowlist: pairing auto-confirmed (variant " + variant
                                        + ") for " + BluetoothPairingPolicy.maskMac(mac));
                    } else {
                        RemoteLogger.log(context, Const.LOG_WARN,
                                "Bluetooth allowlist: setPairingConfirmation failed (variant "
                                        + variant + ") for " + BluetoothPairingPolicy.maskMac(mac));
                    }
                    break;
                case IGNORE_NOT_ALLOWED:
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "Bluetooth allowlist: pairing request from a device outside the allowlist ("
                                    + BluetoothPairingPolicy.maskMac(mac) + "), left to the system");
                    break;
                case IGNORE_VARIANT:
                    RemoteLogger.log(context, Const.LOG_INFO,
                            "Bluetooth allowlist: pairing needs a code (variant " + variant + ") for "
                                    + BluetoothPairingPolicy.maskMac(mac)
                                    + ", manual confirmation required");
                    break;
                default:
                    // IGNORE_DISABLED — политика выключена, не вмешиваемся.
                    break;
            }
        } catch (Throwable e) {
            // Ресивер не должен ронять процесс: исключение здесь = перезапуск лаунчера.
            RemoteLogger.log(context, Const.LOG_WARN,
                    "BluetoothPairingReceiver: unexpected error: " + e.getMessage());
        }
    }

    /** Достаёт устройство-инициатора из extras (недоверенные данные — {@code null}-safe). */
    @SuppressWarnings("deprecation")
    private static BluetoothDevice extractDevice(final Intent intent) {
        try {
            return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        } catch (Throwable e) {
            return null;
        }
    }

    private static int pairingVariant(final Intent intent) {
        try {
            return intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1);
        } catch (Throwable e) {
            return -1;
        }
    }

    /**
     * Варианты, подтверждаемые программно:
     * <ul>
     *   <li>{@code CONSENT}/{@code OOB_CONSENT} — Just Works, «галочка»;</li>
     *   <li>{@code PASSKEY_CONFIRMATION} — «numeric comparison»: код показывается нам, подтверждаем.</li>
     * </ul>
     * PIN/passkey-ввод ({@code PAIRING_VARIANT_PIN}, {@code PASSKEY}, {@code PIN_16_DIGITS}) и
     * {@code DISPLAY_*} — {@code false}: код нам неизвестен либо вводит партнёр,
     * а {@code setPasskey/setPin} привилегированные.
     */
    private static boolean isConfirmableVariant(final int variant) {
        return variant == PAIRING_VARIANT_CONSENT
                || variant == PAIRING_VARIANT_OOB_CONSENT
                || variant == PAIRING_VARIANT_PASSKEY_CONFIRMATION;
    }

    /** Адрес устройства; при отсутствии {@code BLUETOOTH_CONNECT} (API 31+) — {@code null}. */
    @SuppressLint("MissingPermission")
    private static String safeAddress(final BluetoothDevice device) {
        try {
            return device.getAddress();
        } catch (Throwable e) {
            return null;
        }
    }

    /** Программное подтверждение сопряжения ({@code setPairingConfirmation}). */
    @SuppressLint("MissingPermission")
    private static boolean confirmPairing(final BluetoothDevice device) {
        try {
            return device.setPairingConfirmation(true);
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * Пытается подавить системный диалог. Для защищённого broadcast система может проигнорировать
     * abort — это не ошибка: решающим является {@code setPairingConfirmation(true)}.
     */
    private void tryAbortBroadcast() {
        try {
            abortBroadcast();
        } catch (Throwable ignored) {
            // abortBroadcast() доступен не всегда (не ordered / проигнорирован системой).
        }
    }
}
