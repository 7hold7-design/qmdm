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
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;
import kz.qurity.mdm.launcher.util.WifiShutdownPolicy;

/**
 * Управление Wi-Fi на устройстве: гашение радио с <b>резервом на мобильный канал</b> и обратимое
 * восстановление сетей.
 *
 * <p><b>Почему один общий класс.</b> Логику применяют <b>два</b> независимых пути: QR-bootstrap до
 * первой синхронизации ({@link ApnBootstrapManager}) и политика конфигурации
 * ({@code StatusControlService}). Раньше она была продублирована (и путь {@code config.wifi} был
 * «наивным» — без проверки результата и без резерва), из-за чего на Android 10 Wi-Fi оставался
 * включённым, а дефект был не виден в серверных логах ({@code memory-bank/plan-qr-apn.md} §10).
 *
 * <p><b>Порядок гашения.</b> Шаг 1 — {@code WifiManager.setWifiEnabled(false)} (работает для
 * Device Owner на Android 11+); результат <b>проверяется чтением</b>. Шаг 2 (резерв) — если радио
 * выключить не удалось (Android 10 отвергает вызов даже для Device Owner), Device Owner становится
 * владельцем Wi-Fi-конфигураций ({@link Settings.Global#WIFI_DEVICE_OWNER_CONFIGS_LOCKDOWN}) и
 * отключает настроенные сети: устройство уходит на мобильный канал. Радио остаётся включённым —
 * ограничение платформы; оно попадает в лог, а не маскируется.
 *
 * <p><b>Обратимость.</b> Набор отключённых «нами» сетей хранится в несекретных
 * {@code SharedPreferences}; при {@code config.wifi == true} сети возвращаются в строй
 * ({@link #enableWifi}).
 *
 * <p><b>Безопасность.</b> Резерв выполняется только при включённых мобильных данных (гасить
 * единственный канал связи нельзя). Значения Wi-Fi-полей (пароли/SSID) никогда не логируются
 * ({@code 04-security-mdm.md} §1.2).
 *
 * <p><b>Логи без «спама».</b> {@link #disableWifi} вызывается из периодического сервиса (тик 10 с),
 * поэтому повторные исходы не логируются: запись идёт только при <b>смене</b> состояния
 * ({@link #logOnce}).
 */
public final class WifiControlHelper {

    private static final String PREFS = "qmdm_wifi_control";
    private static final String KEY_DISABLED_NETWORKS = "disabled_networks";
    private static final String KEY_LAST_STATE = "last_state";

    private static final String STATE_NONE = "";
    private static final String STATE_RADIO_OFF = "radio_off";
    private static final String STATE_NETWORKS_OFF = "networks_off";
    private static final String STATE_NO_MOBILE = "no_mobile";
    private static final String STATE_NO_NETWORKS = "no_networks";
    private static final String STATE_FAILED = "failed";
    private static final String STATE_RADIO_ON = "radio_on";
    private static final String STATE_HELPER_OFF = "helper_radio_off";
    private static final String STATE_HELPER_FAILED = "helper_failed";
    private static final String STATE_HELPER_UNAVAILABLE = "helper_unavailable";

    /**
     * Окно подтверждения результата помощника. Broadcast асинхронен, а процесс помощника может
     * стартовать «холодным» (замер на RF8NA0A7SPB: ~4,5 с до первого запуска) — слишком короткое
     * окно давало ложный WARN на работающем устройстве.
     */
    private static final int HELPER_VERIFY_ATTEMPTS = 20;
    private static final long HELPER_VERIFY_DELAY_MS = 300L;

    private WifiControlHelper() {
        // утилитный класс
    }

    /**
     * Переводит устройство на мобильный канал: гасит радио Wi-Fi, а при запрете платформы —
     * настроенные сети. Идемпотентно.
     *
     * @return {@code true}, если Wi-Fi выключен или устройство переведено на мобильный канал
     */
    public static boolean disableWifi(Context context) {
        if (context == null) {
            return false;
        }
        WifiManager wifiManager = wifiManager(context);
        if (wifiManager == null) {
            logOnce(context, STATE_FAILED, Const.LOG_WARN, "Wi-Fi not disabled: WifiManager is unavailable");
            return false;
        }
        try {
            if (!wifiManager.isWifiEnabled()) {
                clearState(context);
                return true;
            }
            // Шаг 1: микропомощник (targetSdk 28) — единственный путь переключить РАДИО там, где
            // платформа запрещает вызов нам самим (Android 10 и ниже; см. WifiShutdownPolicy).
            if (tryHelper(context, wifiManager, WifiShutdownPolicy.STATE_DISABLE, false)) {
                logOnce(context, STATE_HELPER_OFF, Const.LOG_INFO,
                        "Wi-Fi disabled (radio, via helper)");
                return true;
            }
            // Шаг 2: прямая попытка — работает для Device Owner на Android 11+.
            boolean accepted = wifiManager.setWifiEnabled(false);
            // Состояние меняется асинхронно (Wi-Fi state machine) — читаем с ожиданием.
            for (int attempt = 0; attempt < 10; attempt++) {
                if (!wifiManager.isWifiEnabled()) {
                    logOnce(context, STATE_RADIO_OFF, Const.LOG_INFO, "Wi-Fi disabled (radio)");
                    return true;
                }
                try {
                    Thread.sleep(300);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            // Android 10: переключение радио запрещено даже Device Owner — переходим к резерву.
            logOnce(context, STATE_FAILED, Const.LOG_WARN, "Wi-Fi radio not disabled (accepted=" + accepted
                    + ", apiLevel=" + android.os.Build.VERSION.SDK_INT + "), switching networks instead");
            return disableWifiNetworks(context, wifiManager);
        } catch (Exception e) {
            logOnce(context, STATE_FAILED, Const.LOG_WARN,
                    "Wi-Fi disable failed (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    /**
     * Резерв для версий, где радио Wi-Fi приложению недоступно: отключает настроенные сети, чтобы
     * устройство ушло на мобильный канал. Идемпотентно — уже отключённые «нами» сети не трогаются,
     * и повторный вызов без изменений <b>не пишет в лог</b> (сервис вызывает каждые 10 с).
     */
    @SuppressLint("MissingPermission")
    private static boolean disableWifiNetworks(Context context, WifiManager wifiManager) {
        if (!Utils.isMobileDataEnabled(context)) {
            logOnce(context, STATE_NO_MOBILE, Const.LOG_WARN,
                    "Wi-Fi left on: mobile data is disabled, keeping the only available link");
            return false;
        }
        try {
            DevicePolicyManager dpm =
                    (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName admin = LegacyUtils.getAdminComponentName(context);
            if (dpm != null && admin != null) {
                // Без этой настройки конфигурации Wi-Fi вправе менять только система, и отключение
                // сети даёт молчаливый отказ (false), а не исключение.
                dpm.setGlobalSetting(admin, Settings.Global.WIFI_DEVICE_OWNER_CONFIGS_LOCKDOWN, "1");
            }
            List<WifiConfiguration> networks = wifiManager.getConfiguredNetworks();
            if (networks == null || networks.isEmpty()) {
                logOnce(context, STATE_NO_NETWORKS, Const.LOG_WARN,
                        "Wi-Fi left on: no configured networks to disable on this device");
                return false;
            }
            SharedPreferences prefs = prefs(context);
            List<Integer> known = WifiShutdownPolicy.parseIds(prefs.getString(KEY_DISABLED_NETWORKS, ""));
            List<Integer> target = new ArrayList<>(known);
            int disabled = 0;
            int alreadyDisabled = 0;
            for (WifiConfiguration network : networks) {
                if (network.status == WifiConfiguration.Status.DISABLED) {
                    alreadyDisabled++;
                    continue;
                }
                try {
                    if (wifiManager.disableNetwork(network.networkId)) {
                        disabled++;
                        if (!target.contains(network.networkId)) {
                            target.add(network.networkId);
                        }
                    }
                } catch (Exception e) {
                    // Один сбойный вызов не срывает обработку остальных сетей.
                }
            }
            prefs.edit().putString(KEY_DISABLED_NETWORKS, WifiShutdownPolicy.formatIds(target)).apply();
            if (disabled > 0) {
                logOnce(context, STATE_NETWORKS_OFF, Const.LOG_INFO,
                        "Wi-Fi networks disabled: " + disabled + " of " + networks.size()
                                + " (radio toggle is forbidden on this Android version;"
                                + " the device uses the mobile channel)");
                return true;
            }
            if (!target.isEmpty()) {
                // Уже переведено на мобильный канал ранее — тихий повтор (лог не пишем).
                return true;
            }
            if (alreadyDisabled > 0) {
                logOnce(context, STATE_NETWORKS_OFF, Const.LOG_INFO,
                        "Wi-Fi networks already disabled (" + alreadyDisabled + ")");
                return true;
            }
            logOnce(context, STATE_FAILED, Const.LOG_WARN,
                    "Wi-Fi radio not disabled and no networks were disabled");
            return false;
        } catch (Exception e) {
            logOnce(context, STATE_FAILED, Const.LOG_WARN,
                    "Wi-Fi network fallback failed (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    /**
     * Разрешает Wi-Fi по конфигурации: пытается включить радио (Android 11+ для Device Owner) и
     * <b>возвращает в строй сети</b>, отключённые резервом (обратимость политики).
     */
    public static void enableWifi(Context context) {
        if (context == null) {
            return;
        }
        WifiManager wifiManager = wifiManager(context);
        if (wifiManager == null) {
            return;
        }
        try {
            if (!wifiManager.isWifiEnabled()) {
                // Симметрично выключению: сначала микропомощник (Android 10 и ниже) —
                // на нём платформа отклонит вызов нам самим так же, как и выключение;
                // затем прямая попытка (Device Owner на Android 11+).
                if (!tryHelper(context, wifiManager, WifiShutdownPolicy.STATE_ENABLE, true)) {
                    wifiManager.setWifiEnabled(true);
                }
            }
            if (wifiManager.isWifiEnabled()) {
                clearState(context);
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Wi-Fi enable failed (" + e.getClass().getSimpleName() + ")");
        }
        restoreWifiNetworks(context, wifiManager);
    }

    /** Восстанавливает сети, которые мы отключали (или тихо — если отключать было нечего). */
    @SuppressLint("MissingPermission")
    private static void restoreWifiNetworks(Context context, WifiManager wifiManager) {
        SharedPreferences prefs = prefs(context);
        List<Integer> known = WifiShutdownPolicy.parseIds(prefs.getString(KEY_DISABLED_NETWORKS, ""));
        if (known.isEmpty()) {
            return;
        }
        int restored = 0;
        for (Integer id : known) {
            try {
                if (wifiManager.enableNetwork(id, false)) {
                    restored++;
                }
            } catch (Exception e) {
                // один сбойный вызов не срывает остальные
            }
        }
        prefs.edit().putString(KEY_DISABLED_NETWORKS, "").apply();
        if (restored > 0) {
            logOnce(context, STATE_RADIO_ON, Const.LOG_INFO, "Wi-Fi networks restored: " + restored);
        }
    }

    /**
     * Пытается переключить радио микропомощником ({@code kz.qurity.mdm.wifioff}, {@code targetSdk 28}).
     *
     * <p><b>Зачем.</b> На Android 10 и ниже платформа отвергает {@code setWifiEnabled} нашему
     * приложению (даже Device Owner), поэтому радио переключает помощник. Решение «звать или нет»
     * — чистая {@link WifiShutdownPolicy#decideHelper} (по API и признаку установки/подписи);
     * здесь только Android-часть: наличие/подпись и сам вызов — {@link WifiOffHelperClient}.
     *
     * <p>Факт подтверждается <b>чтением</b> состояния радио: ответ помощника диагностический
     * («принял вызов» ≠ «состояние изменилось»).
     *
     * @return {@code true}, если радио действительно в нужном состоянии
     */
    private static boolean tryHelper(Context context, WifiManager wifiManager, String state, boolean wantEnabled) {
        String helperState = WifiOffHelperClient.state(context);
        if (!WifiOffHelperClient.STATE_OK.equals(helperState)) {
            if (!WifiOffHelperClient.STATE_NOT_NEEDED.equals(helperState)) {
                // Причина видна в журнале: «тихой» деградации быть не должно (требование F4).
                logOnce(context, STATE_HELPER_UNAVAILABLE + ":" + helperState, Const.LOG_WARN,
                        "Wi-Fi helper is unavailable (" + helperState + "), using the network fallback");
            }
            return false;
        }
        WifiOffHelperClient.Result result = WifiOffHelperClient.call(context, state);
        try {
            for (int attempt = 0; attempt < HELPER_VERIFY_ATTEMPTS; attempt++) {
                if (wifiManager.isWifiEnabled() == wantEnabled) {
                    return true;
                }
                Thread.sleep(HELPER_VERIFY_DELAY_MS);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // SecurityException и прочие отказы — попытка неуспешна, работаем резервом.
        }
        logOnce(context, STATE_HELPER_FAILED, Const.LOG_WARN,
                "Wi-Fi helper did not change the radio state within "
                        + (HELPER_VERIFY_ATTEMPTS * HELPER_VERIFY_DELAY_MS / 1000) + "s (sent="
                        + result.sent + (result.error == null ? "" : ", error=" + result.error)
                        + "), falling back");
        // Кэш «помощник пригоден» мог устареть (пакет удалили/переустановили): сбрасываем,
        // иначе на следующем тике снова ждали бы 6 с и в журнале была бы неточная причина
        // вместо конкретной (`missing`/`mismatch`/`no_permission`).
        WifiOffHelperClient.invalidateCache(context);
        return false;
    }

    private static WifiManager wifiManager(Context context) {
        return (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Пишет в лог только при <b>смене</b> состояния — иначе сервис шумел бы каждые 10 с. */
    private static void logOnce(Context context, String state, int level, String message) {
        SharedPreferences prefs = prefs(context);
        if (state.equals(prefs.getString(KEY_LAST_STATE, STATE_NONE))) {
            return;
        }
        prefs.edit().putString(KEY_LAST_STATE, state).apply();
        RemoteLogger.log(context, level, message);
    }

    private static void clearState(Context context) {
        prefs(context).edit().putString(KEY_LAST_STATE, STATE_NONE).apply();
    }
}
