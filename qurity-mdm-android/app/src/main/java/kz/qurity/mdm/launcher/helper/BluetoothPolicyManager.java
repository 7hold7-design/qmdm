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

import android.annotation.SuppressLint;
import android.app.admin.DevicePolicyManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ComponentName;
import android.content.Context;
import android.os.UserManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.DeviceSecurityReport;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.receiver.BluetoothPairingReceiver;
import kz.qurity.mdm.launcher.util.BluetoothPolicy;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

/**
 * Bluetooth allowlist (V43) — применение политики на устройстве.
 *
 * <p><b>Трёхслойный подход.</b> Публичного per-device whitelist Bluetooth в Android нет:
 * <ol>
 *   <li>предсопряжение разрешённых устройств ({@link BluetoothDevice#createBond()}),</li>
 *   <li>запрет изменения настроек Bluetooth ({@code UserManager.DISALLOW_CONFIG_BLUETOOTH}) —
 *       пользователь не может добавить или забыть устройство через Настройки;</li>
 *   <li>авто-подтверждение сопряжения для устройств из allowlist
 *       ({@link BluetoothPairingReceiver}) — в киоске системный диалог подтвердить некому,
 *       иначе {@code createBond()} откатывается в {@code BOND_NONE} (прогон Ф4b).</li>
 * </ol>
 * Логика diff — в чистом {@link BluetoothPolicy}; здесь только Android-вызовы.
 *
 * <p>Снятие сопряжения с «лишними» устройствами публичным API <b>невозможно</b>
 * ({@code removeBond} — скрытый): они остаются сопряжёнными, но слой 2 не даёт добавить новых.
 * Фактические сопряжённые отправляются в отчёте для compliance ({@code BLUETOOTH_UNEXPECTED_DEVICE}).
 *
 * <p><b>Права.</b> Чтение {@code getBondedDevices} и {@code createBond} на API 31+ требуют
 * {@code BLUETOOTH_CONNECT}; при отсутствии права — управляемая деградация с записью в лог,
 * без падения (проверка выдачи — Ф0 плана).
 */
public final class BluetoothPolicyManager {

    private BluetoothPolicyManager() {
    }

    /**
     * Применяет политику allowlist из конфигурации и дополняет отчёт о безопасности
     * списком фактически сопряжённых устройств.
     *
     * @param config конфигурация с сервера (может быть {@code null})
     * @param report отчёт, в который пишется {@code bondedBluetoothDevices} (не {@code null})
     */
    public static void applyAndReport(Context context, ServerConfig config, DeviceSecurityReport report) {
        if (context == null || report == null) {
            return;
        }
        // Политику накладываем только при включённом режиме и не при «Bluetooth выключен».
        boolean enforce = config != null
                && Boolean.TRUE.equals(config.getBluetoothEnforceAllowlist())
                && !Boolean.FALSE.equals(config.getBluetooth());

        if (Utils.isDeviceOwner(context)) {
            DevicePolicyManager dpm =
                    (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (dpm != null) {
                ComponentName admin = LegacyUtils.getAdminComponentName(context);
                setConfigBluetoothRestriction(context, dpm, admin, enforce);
                if (enforce) {
                    bondAllowed(context, config.getBluetoothAllowedDevices());
                    // Слой 3: авто-подтверждение сопряжения. В киоске системный диалог
                    // подтвердить некому, и созданный createBond() откатывается
                    // (найдено прогоном Ф4b, 2026-12-07). Приёмник подтверждает
                    // ТОЛЬКО устройства из allowlist (см. BluetoothPairingReceiver).
                    BluetoothPairingReceiver.enable(context, config.getBluetoothAllowedDevices());
                } else {
                    BluetoothPairingReceiver.disable(context);
                }
            }
        } else if (enforce) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Bluetooth allowlist set, but app is not device owner — policy not applied");
            BluetoothPairingReceiver.disable(context);
        }

        report.setBondedBluetoothDevices(readBondedMacs(context));
    }

    /** Идемпотентно ставит/снимает {@code DISALLOW_CONFIG_BLUETOOTH}. */
    private static void setConfigBluetoothRestriction(Context context, DevicePolicyManager dpm,
                                                      ComponentName admin, boolean enforce) {
        try {
            if (enforce) {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_BLUETOOTH);
                RemoteLogger.log(context, Const.LOG_INFO, "Bluetooth allowlist: DISALLOW_CONFIG_BLUETOOTH set");
            } else {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_BLUETOOTH);
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Failed to apply Bluetooth config restriction: " + e.getMessage());
        }
    }

    /** Предсопрягает разрешённые устройства, которых ещё нет среди сопряжённых. */
    @SuppressLint("MissingPermission")
    private static void bondAllowed(Context context, String allowlist) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            return;
        }
        List<String> bonded = readBondedMacs(context);
        List<String> toBond = BluetoothPolicy.toBond(allowlist, bonded);
        for (String mac : toBond) {
            try {
                BluetoothDevice device = adapter.getRemoteDevice(mac);
                boolean started = device.createBond();
                RemoteLogger.log(context, Const.LOG_INFO,
                        "Bluetooth allowlist: createBond " + mac + " -> " + started);
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Bluetooth allowlist: failed to bond device: " + e.getMessage());
            }
        }
        List<String> extras = BluetoothPolicy.extras(allowlist, bonded);
        if (!extras.isEmpty()) {
            // Снять сопряжение публичным API нельзя (removeBond — скрытый): только честная диагностика.
            RemoteLogger.log(context, Const.LOG_WARN, "Bluetooth allowlist: " + extras.size()
                    + " bonded device(s) outside the list (cannot unpair via public API)");
        }
    }

    /**
     * MAC сопряжённых устройств (верхний регистр). Пустой список — нет сопряжённых либо
     * нет права {@code BLUETOOTH_CONNECT} (запись в лог без значений MAC).
     */
    @SuppressLint("MissingPermission")
    private static List<String> readBondedMacs(Context context) {
        List<String> result = new ArrayList<>();
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                return result;
            }
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded == null) {
                return result;
            }
            for (BluetoothDevice d : bonded) {
                String addr = d.getAddress();
                if (addr != null && !addr.isEmpty()) {
                    result.add(addr.toUpperCase(Locale.ROOT));
                }
            }
        } catch (SecurityException e) {
            // API 31+: нужен BLUETOOTH_CONNECT (Device Owner выдаёт его сам — см. Ф0 плана).
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Bluetooth allowlist: BLUETOOTH_CONNECT is not granted");
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Bluetooth allowlist: failed to read bonded devices: " + e.getMessage());
        }
        return result;
    }
}
