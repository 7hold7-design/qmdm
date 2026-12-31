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

package kz.qurity.mdm.launcher;

public class Const {

    public static final int TASK_SUCCESS = 0;
    public static final int TASK_ERROR = 1;
    public static final int TASK_NETWORK_ERROR = 2;

    public static final String ACTION_SERVICE_STOP = "SERVICE_STOP";
    public static final String ACTION_SHOW_LAUNCHER = "SHOW_LAUNCHER";
    public static final String ACTION_ENABLE_SETTINGS = "ENABLE_SETTINGS";
    public static final String ACTION_PERMISSIVE_MODE = "PERMISSIVE_MODE";          // Temporary action
    public static final String ACTION_TOGGLE_PERMISSIVE = "TOGGLE_PERMISSIVE";      // Permanent action
    public static final String ACTION_STOP_CONTROL = "STOP_CONTROL";
    public static final String ACTION_EXIT = "EXIT";
    public static final String ACTION_HIDE_SCREEN = "HIDE_SCREEN";
    public static final String ACTION_UPDATE_CONFIGURATION = "UPDATE_CONFIGURATION";
    public static final String ACTION_POLICY_VIOLATION = "ACTION_POLICY_VIOLATION";
    public static final String ACTION_INSTALL_COMPLETE = "INSTALL_COMPLETE";
    public static final String ACTION_DISABLE_BLOCK_WINDOW = "DISABLE_BLOCK_WINDOW";

    /**
     * Локальный broadcast: показать сообщение администратора (Этап 1).
     *
     * <p>Локальный (не системный) — сообщение показывается внутри приложения, и его сигнал
     * не должен выходить за пределы процесса. Идентификатор рассылки — в {@link #EXTRA_MESSAGE_ID}.
     */
    public static final String ACTION_SHOW_MESSAGE = "SHOW_MESSAGE";

    /** Дополнительное поле {@link #ACTION_SHOW_MESSAGE}: {@code messageId} рассылки. */
    public static final String EXTRA_MESSAGE_ID = "kz.qurity.mdm.MESSAGE_ID";

    /**
     * Дополнительное поле «лаунчер поднят ради сообщения о запрете приложения»: пакет, доступ
     * к которому запрещён ({@code blockUnlistedApps}).
     *
     * <p>Передаётся и в {@link #ACTION_HIDE_SCREEN} (broadcast — если лаунчер уже на экране),
     * и в интенте {@code MainActivity}: у {@code singleInstance}-активности broadcast может не
     * дойти, а сообщение показать нужно в обоих случаях. Само решение о возврате (штатный
     * лаунчер вместо Qurity MDM при {@code runDefaultLauncher}) принимает {@code MainActivity}.
     */
    public static final String EXTRA_BLOCKED_PACKAGE = "kz.qurity.mdm.BLOCKED_PACKAGE";

    /**
     * Переключение киоска командой сервера (push {@code enableKiosk}/{@code disableKiosk}).
     * Обрабатывается {@code MainActivity}: решение принимает {@link ProUtils#kioskModeRequired},
     * учитывающий локальный флаг {@code SettingsHelper#setKioskOverride}.
     */
    public static final String ACTION_KIOSK_MODE = "KIOSK_MODE";

    /** Дополнительное поле {@link #ACTION_KIOSK_MODE}: {@code true} — включить киоск. */
    public static final String KIOSK_MODE_ENABLED = "KIOSK_MODE_ENABLED";

    /**
     * Сигнал «режим Потеряно включён» — показать экран потери (анти-кража, V66). Локальный:
     * решение принимает {@code MainActivity}/{@code LockActivity} по конфигурации, broadcast лишь
     * ускоряет реакцию на push {@code lostModeChanged}.
     */
    public static final String ACTION_LOST_MODE = "kz.qurity.mdm.LOST_MODE";

    /**
     * Сигнал «обновить Lost-вид уже показанного экрана потери». Локальный, обновляет только блок
     * контактов на ЖИВОМ {@code LockActivity} (без пересоздания активности).
     *
     * <p><b>Почему отдельный от {@link #ACTION_LOST_MODE}</b> (дефект 2026-12-31, найден прогоном
     * на устройстве): {@code ACTION_LOST_MODE} обрабатывает и {@code MainActivity} (показывает экран
     * потери), и {@code LockActivity}. Повторная отправка этого же сигнала из «уже показан»-ветки
     * {@code MainActivity.showLostModeScreen()} доставлялась ресиверу {@code MainActivity} синхронно
     * (LocalBroadcastManager) → рекурсивный цикл «broadcast → showLostModeScreen → broadcast …»,
     * шторм логов в БД и ANR лаунчера. Обновление живого экрана идёт отдельным действием, которое
     * {@code MainActivity} НЕ слушает (по образцу {@code LockActivity.ACTION_MESSAGE_CHANGED}).
     */
    public static final String ACTION_LOST_MODE_REFRESH = "kz.qurity.mdm.LOST_MODE_REFRESH";

    /**
     * Сигнал «режим Потеряно снят» — закрыть экран потери. Локальный; отдельный от
     * {@code LockActivity.ACTION_CLOSE_LOCK} (admin-сигнал не должен гасить Lost-экран, как и
     * SIM-экран — см. дефект 2026-12-17).
     */
    public static final String ACTION_CLOSE_LOST_LOCK = "kz.qurity.mdm.LOST_MODE_CLOSE";

    /** Сигнал управления сиреной (анти-кража). Дополнительное поле — {@link #EXTRA_SIREN_ENABLED}. */
    public static final String ACTION_SIREN = "kz.qurity.mdm.SIREN";

    /** Дополнительное поле {@link #ACTION_SIREN}: {@code true} — включить сирену, {@code false} — выключить. */
    public static final String EXTRA_SIREN_ENABLED = "SIREN_ENABLED";

    /** Дополнительное поле {@link #ACTION_SIREN}: длительность сирены в секундах. */
    public static final String EXTRA_SIREN_DURATION_SEC = "SIREN_DURATION_SEC";

    public static final String EXTRA_ENABLED = "ENABLED";

    public static long CONNECTION_TIMEOUT = 10000;
    public static final String STATUS_OK = "OK";
    public static final String PACKAGE_NAME = "PACKAGE_NAME";
    public static final String POLICY_VIOLATION_CAUSE = "POLICY_VIOLATION_CAUSE";
    public static final String RESTORED_ACTIVITY = "RESTORED_ACTIVITY";

    public static final int GPS_ON_REQUIRED = 1;
    public static final int GPS_OFF_REQUIRED = 2;
    public static final int MOBILE_DATA_ON_REQUIRED = 3;
    public static final int MOBILE_DATA_OFF_REQUIRED = 4;

    public static final String PREFERENCES = "PREFERENCES";

    public static final int PREFERENCES_ON = 1;
    public static final int PREFERENCES_OFF = 0;

    public static final String PREFERENCES_ADMINISTRATOR = "PREFERENCES_ADMINISTRATOR";
    public static final String PREFERENCES_OVERLAY = "PREFERENCES_OVERLAY";
    public static final String PREFERENCES_USAGE_STATISTICS = "PREFERENCES_USAGE_STATISTICS";
    public static final String PREFERENCES_ACCESSIBILITY_SERVICE = "PREFERENCES_ACCESSIBILITY_SERVICE";
    public static final String PREFERENCES_DEVICE_OWNER = "PREFERENCES_DEVICE_OWNER";
    public static final String PREFERENCES_UNKNOWN_SOURCES = "PREFERENCES_UNKNOWN_SOURCES";
    public static final String PREFERENCES_DISABLE_LOCATION = "PREFERENCES_DISABLE_LOCATION";
    public static final String PREFERENCES_MIUI_PERMISSIONS = "PREFERENCES_MIUI_PERMISSIONS";
    public static final String PREFERENCES_MIUI_DEVELOPER = "PREFERENCES_MIUI_DEVELOPER";
    public static final String PREFERENCES_MIUI_OPTIMIZATION = "PREFERENCES_MIUI_OPTIMIZATION";
    public static final String PREFERENCES_LOG_STRING = "PREFERENCES_LOG_STRING";
    public static final String PREFERENCES_DATA_TOKEN = "PREFERENCES_DATA_TOKEN";
    public static final String PREFERENCES_ALL_FILES_ACCESS = "PREFERENCES_ALL_FILES_ACCESS";
    public static final int MIUI_PERMISSIONS = 0;
    public static final int MIUI_DEVELOPER = 1;
    public static final int MIUI_OPTIMIZATION = 2;

    public static final String LOG_TAG = "QurityMDM";


    public static final String LAUNCHER_RESTARTER_PACKAGE_ID = "kz.qurity.mdm.emuilauncherrestarter";
    public static final String LAUNCHER_RESTARTER_OLD_VERSION = "oldVersion";

    public static final String SETTINGS_PACKAGE_NAME = "com.android.settings";
    public static final String GSF_PACKAGE_NAME = "com.google.android.gsf";
    public static final String SYSTEM_UI_PACKAGE_NAME = "com.android.systemui";
    public static final String KIOSK_BROWSER_PACKAGE_NAME = "kz.qurity.mdm.kiosk";
    public static final String APUPPET_PACKAGE_NAME = "kz.qurity.mdm.control";
    public static final String APUPPET_SERVICE_CLASS_NAME = "kz.qurity.mdm.control.GestureDispatchService";

    /**
     * Класс нашего собственного accessibility-сервиса (B3).
     *
     * <p>Нужен для программного включения сервиса: команда «снимок экрана» выполняется
     * через {@code AccessibilityService.takeScreenshot()}, а он недоступен, пока сервис
     * не подключён системой. Класс обязан совпадать с {@code <service>} в
     * {@code AndroidManifest.xml} — иначе в настройках появился бы несуществующий компонент.
     *
     * <p>Имя пакета подставляется из {@code Context} (см. {@code AccessibilityServiceHelper}),
     * а не хардкодится: при смене {@code applicationId} жёсткая строка молча указывала бы в никуда.
     */
    public static final String ACCESSIBILITY_SERVICE_CLASS_NAME =
            "kz.qurity.mdm.launcher.pro.service.CheckForegroundAppAccessibilityService";

    /** Состояние функции accessibility в целом ({@code Settings.Secure.ACCESSIBILITY_ENABLED}). */
    public static final int ACCESSIBILITY_FLAG_ENABLED = 1;
    public static final int ACCESSIBILITY_FLAG_DISABLED = 0;

    public static final String QR_BASE_URL_ATTR = "kz.qurity.mdm.BASE_URL";
    public static final String QR_SECONDARY_BASE_URL_ATTR = "kz.qurity.mdm.SECONDARY_BASE_URL";
    public static final String QR_SERVER_PROJECT_ATTR = "kz.qurity.mdm.SERVER_PROJECT";
    public static final String QR_DEVICE_ID_ATTR = "kz.qurity.mdm.DEVICE_ID";
    public static final String QR_LEGACY_DEVICE_ID_ATTR = "kz.qurity.mdm.legacy.DEVICE_ID";
    public static final String QR_DEVICE_ID_USE_ATTR = "kz.qurity.mdm.DEVICE_ID_USE";
    public static final String QR_CUSTOMER_ATTR = "kz.qurity.mdm.CUSTOMER";
    public static final String QR_CONFIG_ATTR = "kz.qurity.mdm.CONFIG";
    public static final String QR_GROUP_ATTR = "kz.qurity.mdm.GROUP";
    public static final String QR_OPEN_WIFI_ATTR = "kz.qurity.mdm.OPEN_WIFI";
    /**
     * APN для применения сразу при развёртывании (JSON-массив точек) — чтобы мобильные данные
     * поднялись до первой синхронизации конфигурации. Разбирается {@code QrApnPolicy}.
     */
    public static final String QR_APN_ATTR = "kz.qurity.mdm.APN";
    /**
     * Разрешение передачи данных в роуминге при развёртывании ({@code "true"}). Нужно, когда APN
     * оператора работает только в роуминге: сервер MDM доступен лишь по этому APN, а конфигурация
     * приезжает по связи — значит флаг обязан попасть в QR.
     */
    public static final String QR_DATA_ROAMING_ATTR = "kz.qurity.mdm.DATA_ROAMING";

    public static final int KIOSK_UNLOCK_CLICK_COUNT = 4;

    public static final String INTENT_PUSH_NOTIFICATION_PREFIX = "kz.qurity.mdm.push.";
    public static final String INTENT_PUSH_NOTIFICATION_EXTRA = "kz.qurity.mdm.PUSH_DATA";

    public static final String WORK_TAG_COMMON = "kz.qurity.mdm.launcher";

    public static final String DEVICE_CHARGING_USB = "usb";
    public static final String DEVICE_CHARGING_AC = "ac";

    public static final String WIFI_STATE_FAILED = "failed";
    public static final String WIFI_STATE_SCANNING = "scanning";
    public static final String WIFI_STATE_CONNECTING = "connecting";



    public static final String MOBILE_SIMSTATE_ABSENT = "absent";
    public static final String MOBILE_SIMSTATE_PIN_REQUIRED = "pinRequired";
    public static final String MOBILE_SIMSTATE_PUK_REQUIRED = "pukRequired";
    public static final String MOBILE_SIMSTATE_LOCKED = "locked";
    public static final String MOBILE_SIMSTATE_READY = "ready";
    public static final String MOBILE_SIMSTATE_NOT_READY = "notReady";
    public static final String MOBILE_SIMSTATE_DISABLED = "disabled";
    public static final String MOBILE_SIMSTATE_RESTRICTED = "restricted";

    public static final int LOG_ERROR = 1;
    public static final int LOG_WARN = 2;
    public static final int LOG_INFO = 3;
    public static final int LOG_DEBUG = 4;
    public static final int LOG_VERBOSE = 5;

    public static final String HEADER_IP_ADDRESS = "X-IP-Address";

    public static final int SCREEN_ORIENTATION_PORTRAIT = 1;
    public static final int SCREEN_ORIENTATION_LANDSCAPE = 2;

    public static final int DIRECTION_LEFT = 0;
    public static final int DIRECTION_RIGHT = 1;
    public static final int DIRECTION_UP = 2;
    public static final int DIRECTION_DOWN = 3;

    public static final int DEFAULT_PUSH_ALARM_KEEPALIVE_TIME_SEC = 300;
    public static final int DEFAULT_PUSH_WORKER_KEEPALIVE_TIME_SEC = 900;
}
