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

package kz.qurity.mdm.launcher.worker;

import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.Environment;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.db.DatabaseHelper;
import kz.qurity.mdm.launcher.db.MessageTable;
import kz.qurity.mdm.launcher.helper.ConfigUpdater;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.AppInventoryRequest;
import kz.qurity.mdm.launcher.json.ArtifactDeclareRequest;
import kz.qurity.mdm.launcher.json.DeviceInfo;
import kz.qurity.mdm.launcher.json.FileListingRequest;
import kz.qurity.mdm.launcher.json.LocalMessage;
import kz.qurity.mdm.launcher.json.MessageAckRequest;
import kz.qurity.mdm.launcher.json.PushMessage;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.remote.RemoteControlStarter;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.task.ConfirmDeviceResetTask;
import kz.qurity.mdm.launcher.task.ConfirmPasswordResetTask;
import kz.qurity.mdm.launcher.util.BackgroundRunner;
import kz.qurity.mdm.launcher.util.FileAccessPolicy;
import kz.qurity.mdm.launcher.util.InstallUtils;
import kz.qurity.mdm.launcher.util.InstalledAppsScanner;
import kz.qurity.mdm.launcher.util.MessageAckSender;
import kz.qurity.mdm.launcher.util.MessageDisplayPolicy;
import kz.qurity.mdm.launcher.util.MessageNotifier;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.ResponseUtils;
import kz.qurity.mdm.launcher.util.SirenPlayer;
import kz.qurity.mdm.launcher.util.SystemUtils;
import kz.qurity.mdm.launcher.util.Utils;
import kz.qurity.mdm.launcher.worker.ArtifactUploadWorker;

import okhttp3.ResponseBody;
import retrofit2.Response;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import android.os.Build;
public class PushNotificationProcessor {
    public static void process(PushMessage message, Context context) {
        // Direct Boot: до разблокировки недоступны внешнее хранилище (файлы, APK), CE-кэш,
        // а WorkManager ещё не инициализирован. Но часть команд НЕ требует CE и должна
        // выполняться в locked-режиме — в первую очередь reboot (DevicePolicyManager).
        // Остальные откладываем: сервер повторно доставит их после USER_UNLOCKED.
        if (!kz.qurity.mdm.launcher.util.StorageHelper.isUserUnlocked(context)
                && !isLockedBootSupported(message.getMessageType())) {
            RemoteLogger.log(context, Const.LOG_INFO,
                    "Deferring push message until user unlock: " + message.getMessageType());
            return;
        }
        RemoteLogger.log(context, Const.LOG_INFO, "Got Push Message, type " + message.getMessageType());
        if (message.getMessageType().equals(PushMessage.TYPE_CONFIG_UPDATED)) {
            // Update local configuration
            ConfigUpdater.notifyConfigUpdate(context);
            // The configUpdated should be broadcasted after the configuration update is completed
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_RUN_APP)) {
            // Run application
            runApplication(context, message.getPayloadJSON());
            // Do not broadcast this message to other apps
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_UNINSTALL_APP)) {
            // Uninstall application
            BackgroundRunner.run(() -> uninstallApplication(context, message.getPayloadJSON()));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_DELETE_FILE)) {
            // Delete file
            BackgroundRunner.run(() -> deleteFile(context, message.getPayloadJSON()));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_DELETE_DIR)) {
            // Delete directory recursively
            BackgroundRunner.run(() -> deleteDir(context, message.getPayloadJSON()));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_PURGE_DIR)) {
            // Purge directory (delete all files recursively)
            BackgroundRunner.run(() -> purgeDir(context, message.getPayloadJSON()));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_PERMISSIVE_MODE)) {
            // Turn on permissive mode
            LocalBroadcastManager.getInstance(context).
                    sendBroadcast(new Intent(Const.ACTION_PERMISSIVE_MODE));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_RUN_COMMAND)) {
            // Run a command-line script
            BackgroundRunner.run(() -> runCommand(context, message.getPayloadJSON()));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_REBOOT)) {
            // Reboot a device
            BackgroundRunner.run(() -> reboot(context));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_PASSWORD_RESET)) {
            // Сброс пароля/PIN экрана блокировки (через reset-token, CE не требуется)
            BackgroundRunner.run(() -> resetPassword(context));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_WIPE_DATA)) {
            // Полный сброс к заводским настройкам (DevicePolicyManager.wipeData)
            BackgroundRunner.run(() -> wipeData(context));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_REQUEST_SCREENSHOT)) {
            // Снимок экрана (B3): ответ уходит артефактом, а не push-ом.
            // Работаем через WorkManager: передача файла должна пережить обрыв сети
            // и перезапуск приложения (см. ArtifactUploadWorker).
            scheduleArtifactUpload(context, message, PushMessage.TYPE_REQUEST_SCREENSHOT);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_PULL_FILE)) {
            // Выгрузка файла с устройства (B3) — тоже артефактом.
            scheduleArtifactUpload(context, message, PushMessage.TYPE_PULL_FILE);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_LIST_FILES)) {
            // Перечисление каталога (B3): ответ — снимок каталога, артефакт не создаётся.
            BackgroundRunner.run(() -> listFiles(context, message.getPayloadJSON()));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_SCAN_APPS)) {
            // Инвентарь приложений (V41): ответ — снимок списка приложений, артефакт не создаётся.
            BackgroundRunner.run(() -> scanApps(context));
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_START_REMOTE_CONTROL)) {
            // Сессия удалённого управления (G10): поднимаем foreground-сервис с уведомлением.
            // Сервис сам подтвердит готовность на сервере (claim) и получит токен — в push
            // токена нет: брокер не место для секретов.
            RemoteControlStarter.start(context);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_STOP_REMOTE_CONTROL)) {
            // Остановка: пользователь обязан увидеть, что наблюдение прекратилось.
            RemoteControlStarter.stop(context);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_ENABLE_KIOSK)) {
            // Киоск включён командой (действие геозоны ENABLE_KIOSK): команда имеет приоритет
            // над полем kioskMode конфигурации (для включения достаточно заданного mainApp).
            setKioskMode(context, true);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_DISABLE_KIOSK)) {
            // Киоск выключен командой (действие геозоны DISABLE_KIOSK).
            setKioskMode(context, false);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_MESSAGE)) {
            // Сообщение администратора (Этап 1): в локальную очередь → показ пользователю
            // (диалог в лаунчере + уведомление) → подтверждение показа на сервер.
            handleAdminMessage(context, message);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_LOST_MODE_CHANGED)) {
            // Режим «Потеряно» (V66) включён/выключен: перечитываем конфигурацию (в ней актуальный
            // lostMode) — как configUpdated. Экран потери/снятие применяет ConfigUpdater + MainActivity.
            ConfigUpdater.notifyConfigUpdate(context);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_PLAY_SIREN)) {
            // Сирена (анти-кража): громкий звук для поиска устройства. Работает в Direct Boot.
            handleSiren(context, message.getPayloadJSON(), true);
            return;
        } else if (message.getMessageType().equals(PushMessage.TYPE_STOP_SIREN)) {
            handleSiren(context, null, false);
            return;
        }

        // Send broadcast to all plugins
        Intent intent = new Intent(Const.INTENT_PUSH_NOTIFICATION_PREFIX + message.getMessageType());
        JSONObject jsonObject = message.getPayloadJSON();
        if (jsonObject != null) {
            intent.putExtra(Const.INTENT_PUSH_NOTIFICATION_EXTRA, jsonObject.toString());
        }
        context.sendBroadcast(intent);
    }

    /**
     * Переключает киоск командой сервера (действия геозон {@code ENABLE_KIOSK}/{@code DISABLE_KIOSK}).
     *
     * <p><b>Что меняется.</b> Только локальный флаг «киоск требуется»
     * ({@link SettingsHelper#setKioskOverride}); конфигурация не меняется. Сам режим применяет
     * {@code MainActivity} через единую политику ({@code KioskCommandPolicy}) — запуск COSU-режима
     * требует активной Activity, поэтому решение принимается в лаунчере, а не здесь.
     *
     * <p><b>Зачем флаг, а не только broadcast.</b> Лаунчер может быть перезапущен (обновление,
     * перезагрузка): без сохранённого флага режим вернулся бы к значению конфигурации, и выключенный
     * киоск включился бы сам.
     *
     * <p><b>Дополнительно при выключении.</b> Пакет снимается с белого списка lock task: если
     * лаунчер сейчас в COSU-режиме, система выйдет из lock task даже когда Activity недоступна
     * и broadcast обрабатывать некому ({@code ProUtils.unlockKiosk} делает то же самое из Activity).
     */
    private static void setKioskMode(Context context, boolean enabled) {
        try {
            SettingsHelper.getInstance(context).setKioskOverride(enabled);
            if (!enabled && Utils.isDeviceOwner(context)) {
                // Единая точка выхода из lock task (та же, что из Activity) — здесь
                // активной Activity нет, поэтому перегрузка с Context.
                ProUtils.unlockKiosk(context);
            }
            LocalBroadcastManager.getInstance(context).sendBroadcast(
                    new Intent(Const.ACTION_KIOSK_MODE).putExtra(Const.KIOSK_MODE_ENABLED, enabled));
            RemoteLogger.log(context, Const.LOG_INFO,
                    "Kiosk mode " + (enabled ? "enabled" : "disabled") + " by a push message");
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Kiosk mode switch failed: " + e.getMessage());
        }
    }

    /**
     * Сирена режима «Потеряно» (V66). Работает в Direct Boot (звук не требует CE-хранилища),
     * поэтому {@link #isLockedBootSupported} её пропускает.
     *
     * <p>Длительность — из payload ({@code durationSec}); авто-остановка через
     * {@link SirenPlayer}. Значение — данные сервера, но это целое число (кладёт сервер).
     */
    private static void handleSiren(Context context, JSONObject payload, boolean start) {
        try {
            if (!start) {
                SirenPlayer.stop(context);
                return;
            }
            int durationSec = payload != null ? payload.optInt("durationSec", 0) : 0;
            SirenPlayer.play(context, durationSec);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Siren command failed: " + e.getMessage());
        }
    }

    private static void runApplication(Context context, JSONObject payload) {
        if (payload == null) {
            return;
        }
        try {
            String pkg = payload.getString("pkg");
            String action = payload.optString("action", null);
            JSONObject extras = payload.optJSONObject("extra");
            Intent launchIntent = context.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launchIntent != null) {
                if (action != null) {
                    launchIntent.setAction(action);
                }
                if (extras != null) {
                    Iterator<String> keys = extras.keys();
                    String key;
                    while (keys.hasNext()) {
                        key = keys.next();
                        Object value = extras.get(key);
                        if (value instanceof String) {
                            launchIntent.putExtra(key, (String) value);
                        } else if (value instanceof Integer) {
                            launchIntent.putExtra(key, ((Integer) value).intValue());
                        } else if (value instanceof Float) {
                            launchIntent.putExtra(key, ((Float) value).floatValue());
                        } else if (value instanceof Boolean) {
                            launchIntent.putExtra(key, ((Boolean) value).booleanValue());
                        }
                    }
                }

                // These magic flags are found in the source code of the default Android launcher
                // These flags preserve the app activity stack (otherwise a launch activity appears at the top which is not correct)
                launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                context.startActivity(launchIntent);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void uninstallApplication(Context context, JSONObject payload) {
        if (payload == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "Uninstall request failed: no package specified");
            return;
        }
        if (!Utils.isDeviceOwner(context)) {
            // Require device owner for non-interactive uninstallation
            RemoteLogger.log(context, Const.LOG_WARN, "Uninstall request failed: no device owner");
            return;
        }

        try {
            String pkg = payload.getString("pkg");
            InstallUtils.silentUninstallApplication(context, pkg);
            RemoteLogger.log(context, Const.LOG_INFO, "Uninstalled application: " + pkg);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Uninstall request failed: " + e.getMessage());
            e.printStackTrace();
        }
    }


    private static void deleteFile(Context context, JSONObject payload) {
        if (payload == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "File delete failed: no path specified");
            return;
        }
        String path = null;
        try {
            path = payload.getString("path");
            File file = buildFile(path);
            if (file == null) {
                RemoteLogger.log(context, Const.LOG_WARN, "File delete failed: empty path");
                return;
            }
            if (!file.exists()) {
                RemoteLogger.log(context, Const.LOG_WARN, "File delete failed: not found: " + file.getAbsolutePath());
                return;
            }
            if (file.isDirectory()) {
                RemoteLogger.log(context, Const.LOG_WARN, "File delete failed: path is a directory: " + file.getAbsolutePath());
                return;
            }
            boolean deleted = file.delete();
            if (deleted && !file.exists()) {
                RemoteLogger.log(context, Const.LOG_INFO, "Deleted file: " + file.getAbsolutePath());
            } else {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "File delete failed: " + file.getAbsolutePath()
                                + ", exists=" + file.exists()
                                + ", canWrite=" + file.canWrite()
                                + ", isStorageManager=" + isStorageManager());
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "File delete failed: " + (path != null ? path : "?") + ": " + e.getMessage());
            e.printStackTrace();
        }
    }
    private static File buildFile(String path) {
        if (path == null || path.isEmpty()) {
            return null;
        }

        String relativePart = path.startsWith("/") ? path.substring(1) : path;
        File external = new File(Environment.getExternalStorageDirectory(), relativePart);
        if (external.exists()) {
            return external;
        }

        if (path.startsWith("/")) {
            File absolute = new File(path);
            if (absolute.exists()) {
                return absolute;
            }
        }

        return external;
    }
    private static boolean deleteRecursive(File fileOrDirectory) {
        if (fileOrDirectory == null || !fileOrDirectory.exists()) {
            return true;
        }
        boolean allOk = true;
        if (fileOrDirectory.isDirectory()) {
            File[] children = fileOrDirectory.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!deleteRecursive(child)) {
                        allOk = false;
                    }
                }
            }
        }
        boolean deleted = fileOrDirectory.delete();
        return allOk && deleted;
    }

    private static boolean isStorageManager() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                && Environment.isExternalStorageManager();
    }

    private static void deleteDir(Context context, JSONObject payload) {
        if (payload == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "Directory delete failed: no path specified");
            return;
        }
        String path = null;
        try {
            path = payload.getString("path");
            File dir = buildFile(path);
            if (dir == null) {
                RemoteLogger.log(context, Const.LOG_WARN, "Directory delete failed: empty path");
                return;
            }
            if (!dir.exists()) {
                RemoteLogger.log(context, Const.LOG_WARN, "Directory delete failed: not found: " + dir.getAbsolutePath());
                return;
            }
            if (!dir.isDirectory()) {
                RemoteLogger.log(context, Const.LOG_WARN, "Directory delete failed: not a directory: " + dir.getAbsolutePath());
                return;
            }
            boolean deleted = deleteRecursive(dir);
            if (deleted && !dir.exists()) {
                RemoteLogger.log(context, Const.LOG_INFO, "Deleted directory: " + dir.getAbsolutePath());
            } else {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Directory delete failed: " + dir.getAbsolutePath()
                                + ", exists=" + dir.exists()
                                + ", canWrite=" + dir.canWrite()
                                + ", isStorageManager=" + isStorageManager());
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Directory delete failed: " + (path != null ? path : "?") + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void purgeDir(Context context, JSONObject payload) {
        if (payload == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "Directory purge failed: no path specified");
            return;
        }
        String path = null;
        try {
            path = payload.getString("path");
            File dir = buildFile(path);
            if (dir == null) {
                RemoteLogger.log(context, Const.LOG_WARN, "Directory purge failed: empty path");
                return;
            }
            if (!dir.exists()) {
                RemoteLogger.log(context, Const.LOG_WARN, "Directory purge failed: not found: " + dir.getAbsolutePath());
                return;
            }
            if (!dir.isDirectory()) {
                RemoteLogger.log(context, Const.LOG_WARN, "Directory purge failed: not a directory: " + dir.getAbsolutePath());
                return;
            }
            File[] children = dir.listFiles();
            if (children == null) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Directory purge failed: cannot list: " + dir.getAbsolutePath());
                return;
            }

            boolean recursive = "1".equals(payload.optString("recursive"));
            int failed = 0;

            for (File child : children) {
                boolean ok;
                if (recursive) {
                    ok = deleteRecursive(child);
                } else {
                    if (child.isDirectory()) {
                        // без recursive подкаталоги не трогаем
                        continue;
                    }
                    ok = child.delete();
                }
                if (!ok && child.exists()) {
                    failed++;
                    RemoteLogger.log(context, Const.LOG_WARN, "Failed to purge: " + child.getAbsolutePath());
                }
            }

            if (failed == 0) {
                RemoteLogger.log(context, Const.LOG_INFO, "Purged directory: " + dir.getAbsolutePath());
            } else {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Directory purge partially failed: " + dir.getAbsolutePath()
                                + ", failed=" + failed
                                + ", isStorageManager=" + isStorageManager());
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Directory purge failed: " + (path != null ? path : "?") + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void runCommand(Context context, JSONObject payload) {
        if (payload == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "Command failed: no command specified");
            return;
        }

        try {
            String command = payload.getString("command");
            Log.d(Const.LOG_TAG, "Executing a command: " + command);
            String result = SystemUtils.executeShellCommand(command, true);
            String msg = "Executed a command: " + command;
            if (!result.equals("")) {
                if (result.length() > 200) {
                    result = result.substring(0, 200) + "...";
                }
                msg += " Result: " + result;
            }
            RemoteLogger.log(context, Const.LOG_DEBUG, msg);

        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Command failed: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void reboot(Context context) {
        RemoteLogger.log(context, Const.LOG_WARN, "Rebooting by a Push message");
        if (Utils.checkAdminMode(context)) {
            if (!Utils.reboot(context)) {
                RemoteLogger.log(context, Const.LOG_WARN, "Reboot failed");
            }
        } else {
            RemoteLogger.log(context, Const.LOG_WARN, "Reboot failed: no permissions");
        }
    }

    /**
     * Сброс пароля/PIN экрана блокировки.
     *
     * <p>Работает в Direct Boot: снятие пароля выполняется через reset-token
     * ({@code DevicePolicyManager.resetPasswordWithToken}) и **не требует** CE-хранилища.
     * Новый пароль не задаётся — устройство остаётся без экранного секрета.
     *
     * <p><b>Ограничение платформы:</b> reset-token активируется только после того, как
     * пользователь хотя бы раз введёт текущий пароль (см. {@link Utils#initPasswordReset}).
     * Если токен не активен, {@link Utils#passwordReset} вернёт {@code false} — это
     * не ошибка кода, а поведение Android: сброс станет возможен после разблокировки.
     *
     * <p>Подтверждение серверу отправляется «облегчённым» способом (без обращения к CE) —
     * иначе в locked-режиме был бы крах на чтении внешнего хранилища.
     */
    private static void resetPassword(Context context) {
        RemoteLogger.log(context, Const.LOG_WARN, "Password reset by a Push message");
        boolean success = false;
        if (!Utils.checkAdminMode(context)) {
            RemoteLogger.log(context, Const.LOG_WARN, "Password reset failed: no permissions");
        } else {
            try {
                // Пустой пароль => снять существующий экранный секрет.
                success = Utils.passwordReset(context, null);
                if (success) {
                    RemoteLogger.log(context, Const.LOG_INFO, "Password reset completed");
                } else {
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "Password reset failed: reset token is not active (user must enter the current password once)");
                }
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN, "Password reset failed: " + e.getMessage());
            }
        }
        confirmDeviceReset(context, success, true);
    }

    /**
     * Полный сброс к заводским настройкам через {@code DevicePolicyManager.wipeData(0)}.
     *
     * <p>Работает в Direct Boot (CE не требуется). Опасная необратимая операция —
     * инициируется только по явной команде администратора из панели и требует его
     * подтверждения в UI (ввод подтверждающего слова).
     */
    private static void wipeData(Context context) {
        RemoteLogger.log(context, Const.LOG_WARN, "Factory reset by a Push message");
        if (!Utils.checkAdminMode(context)) {
            RemoteLogger.log(context, Const.LOG_WARN, "Factory reset failed: no permissions");
            confirmDeviceReset(context, false, false);
            return;
        }

        // ВАЖНО (порядок операций из правил клиента): сначала подтверждаем действие на сервере,
        // и только затем выполняем необратимый wipeData. Иначе устройство уйдёт в сброс и
        // подтверждение уже не сможет уйти.
        final DeviceInfo deviceInfo = new DeviceInfo();
        try {
            deviceInfo.setDeviceId(SettingsHelper.getInstance(context).getDeviceId());
            deviceInfo.setFactoryReset(true);
            deviceInfo.setAndroidVersion(Build.VERSION.RELEASE);
            deviceInfo.setModel(Build.MODEL);
            deviceInfo.setManufacturer(Build.MANUFACTURER);
            deviceInfo.setApiLevel(Build.VERSION.SDK_INT);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Factory reset aborted: " + e.getMessage());
            return;
        }

        new ConfirmDeviceResetTask(context) {
            @Override
            protected void onPostExecute(Integer result) {
                if (result == null || result != Const.TASK_SUCCESS) {
                    // Сервер не подтвердил — НЕ выполняем необратимую операцию
                    RemoteLogger.log(context, Const.LOG_WARN, "Failed to confirm factory reset on server, aborting");
                    return;
                }
                if (!Utils.factoryReset(context)) {
                    RemoteLogger.log(context, Const.LOG_WARN, "Factory reset failed");
                } else {
                    RemoteLogger.log(context, Const.LOG_INFO, "Factory reset initiated");
                }
            }
        }.execute(deviceInfo);
    }

    /**
     * Отправляет серверу факт выполнения опасной операции.
     *
     * <p>В Direct Boot используется «облегчённый» DeviceInfo без CE-полей (список приложений,
     * файлов, IMEI/ICCID): полноценный {@code getDeviceInfo(ctx, true, true)} обращается к
     * внешнему хранилищу и локальной БД конфигурации и упал бы в locked-режиме.
     * Серверу здесь важны только {@code deviceId} и сам факт подтверждения.
     *
     * <p>Для сброса пароля используется отдельный эндпоинт подтверждения
     * ({@code /rest/plugins/devicereset/public/password/{number}}), как в остальном коде
     * (см. {@code ConfigUpdater.checkPasswordReset}).
     *
     * @param passwordReset {@code true} — подтверждение сброса пароля, {@code false} — сброса к заводским.
     */
    private static void confirmDeviceReset(final Context context, boolean success, boolean passwordReset) {
        try {
            final DeviceInfo deviceInfo = new DeviceInfo();
            deviceInfo.setDeviceId(SettingsHelper.getInstance(context).getDeviceId());
            // factoryReset=true трактуется сервером как «подтверждаю сброс»
            deviceInfo.setFactoryReset(success);
            deviceInfo.setAndroidVersion(Build.VERSION.RELEASE);
            deviceInfo.setModel(Build.MODEL);
            deviceInfo.setManufacturer(Build.MANUFACTURER);
            deviceInfo.setApiLevel(Build.VERSION.SDK_INT);

            if (passwordReset) {
                new ConfirmPasswordResetTask(context).execute(deviceInfo);
            } else {
                new ConfirmDeviceResetTask(context).execute(deviceInfo);
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Failed to confirm device reset: " + e.getMessage());
        }
    }

    /**
     * Ставит задачу выгрузки артефакта по push-команде удалённой поддержки.
     *
     * <p><b>Почему через WorkManager, а не сразу.</b> Передача файла может не удаться по
     * сети — её нужно повторить, в том числе после перезапуска приложения. Кроме того,
     * снимок экрана требует живого accessibility-сервиса, который мог быть ещё не подключён.
     *
     * <p><b>Что берём из payload.</b> {@code artifactId} — это запись, созданная сервером
     * при отправке команды. Передаём её дальше, чтобы {@code declare} переиспользовал запись,
     * а не создавал вторую (иначе исходная навсегда осталась бы «ожидает устройство»).
     * {@code path} используется только для файловых команд и обязательно проходит
     * клиентскую проверку в {@code ArtifactUploadWorker}.
     */
    private static void scheduleArtifactUpload(Context context, PushMessage message, String messageType) {
        JSONObject payload = message.getPayloadJSON();
        Long artifactId = null;
        String path = null;
        if (payload != null) {
            // optLong: сервер передаёт число; при отсутствии получим 0 и трактуем как «нет id».
            long id = payload.optLong("artifactId", 0L);
            artifactId = id > 0 ? id : null;
            path = payload.optString("path", null);
        }

        String kind = PushMessage.TYPE_REQUEST_SCREENSHOT.equals(messageType)
                ? ArtifactDeclareRequest.KIND_SCREENSHOT
                : ArtifactDeclareRequest.KIND_PULLED_FILE;

        RemoteLogger.log(context, Const.LOG_INFO,
                "Remote support command: " + messageType + " (artifact " + artifactId + ")");
        ArtifactUploadWorker.schedule(context, artifactId, kind, path, null);
    }

    /**
     * Отправляет серверу снимок каталога (ответ на команду {@code listFiles}).
     *
     * <p><b>Почему не артефакт.</b> Перечисление — это метаданные каталога, а не содержимое
     * файла: они уходят в отдельную запись ({@code device_file_listings}), и артефакт для них
     * не создаётся. Иначе в списке артефактов висела бы запись, которую никто не закроет.
     *
     * <p><b>Путь проверяется клиентским белым списком</b> ({@link FileAccessPolicy}): он
     * пришёл через push, то есть из сети.
     */
    private static void listFiles(Context context, JSONObject payload) {
        if (payload == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "List files failed: no path specified");
            return;
        }
        String rawPath = payload.optString("path", null);
        if (!FileAccessPolicy.isAllowed(rawPath)) {
            RemoteLogger.log(context, Const.LOG_WARN, "List files failed: path is not allowed");
            return;
        }

        try {
            File dir = new File(rawPath);
            if (!dir.exists() || !dir.isDirectory()) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "List files failed: not a directory: " + rawPath);
                return;
            }
            File[] children = dir.listFiles();
            if (children == null) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "List files failed: cannot list: " + rawPath);
                return;
            }

            FileListingRequest listing = new FileListingRequest();
            listing.setPath(FileAccessPolicy.normalize(rawPath));
            List<FileListingRequest.FileEntry> entries = new ArrayList<>();
            boolean truncated = false;
            for (File child : children) {
                if (entries.size() >= FileListingRequest.MAX_ENTRIES) {
                    // Каталог /sdcard может содержать десятки тысяч файлов: обрезаем сами
                    // и честно сообщаем об этом серверу — панель не примет часть за целое.
                    truncated = true;
                    break;
                }
                FileListingRequest.FileEntry entry = new FileListingRequest.FileEntry();
                entry.setName(child.getName());
                entry.setPath(child.getAbsolutePath());
                entry.setDirectory(child.isDirectory());
                entry.setSize(child.isDirectory() ? null : child.length());
                entry.setLastModified(child.lastModified());
                entry.setReadable(child.canRead());
                entries.add(entry);
            }
            listing.setEntries(entries);
            listing.setTruncated(truncated);

            SettingsHelper settingsHelper = SettingsHelper.getInstance(context);
            String project = settingsHelper.getServerProject();
            String deviceId = settingsHelper.getDeviceId();

            Response<ResponseBody> response = null;
            try {
                response = ServerServiceKeeper.getServerServiceInstance(context)
                        .sendFileListing(project, deviceId, listing).execute();
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "List files failed (primary): " + e.getMessage());
            }
            if (!ResponseUtils.isSuccessful(response)) {
                try {
                    ServerServiceKeeper.getSecondaryServerServiceInstance(context)
                            .sendFileListing(project, deviceId, listing).execute();
                } catch (Exception e) {
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "List files failed (secondary): " + e.getMessage());
                }
            }
            RemoteLogger.log(context, Const.LOG_INFO,
                    "Directory listing sent: " + rawPath + " (" + entries.size() + " entries)");
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "List files failed: " + e.getMessage());
        }
    }

    /**
     * Отправляет серверу снимок установленных приложений (ответ на команду {@code scanApps}, V41).
     *
     * <p><b>Почему не артефакт.</b> Это метаданные (пакеты/имена/версии), а не файл: они уходят
     * в отдельную запись ({@code device_apps}). Артефакт для них не создаётся — иначе в списке
     * артефактов висела бы запись, которую никто не закроет.
     *
     * <p>Отправка идёт в оба контура (primary → secondary), как и остальные вызовы клиента.
     */
    private static void scanApps(Context context) {
        try {
            AppInventoryRequest inventory = InstalledAppsScanner.scan(context);

            SettingsHelper settingsHelper = SettingsHelper.getInstance(context);
            String project = settingsHelper.getServerProject();
            String deviceId = settingsHelper.getDeviceId();

            Response<ResponseBody> response = null;
            try {
                response = ServerServiceKeeper.getServerServiceInstance(context)
                        .sendAppInventory(project, deviceId, inventory).execute();
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "App scan failed (primary): " + e.getMessage());
            }
            if (!ResponseUtils.isSuccessful(response)) {
                try {
                    ServerServiceKeeper.getSecondaryServerServiceInstance(context)
                            .sendAppInventory(project, deviceId, inventory).execute();
                } catch (Exception e) {
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "App scan failed (secondary): " + e.getMessage());
                }
            }
            RemoteLogger.log(context, Const.LOG_INFO, "App inventory sent: "
                    + (inventory.getEntries() != null ? inventory.getEntries().size() : 0) + " entries");
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "App scan failed: " + e.getMessage());
        }
    }

    /**
     * Сообщение администратора: очередь → показ → подтверждение.
     *
     * <p><b>Почему через локальную БД.</b> Сообщение может прийти, когда лаунчер перезапущен или
     * устройство ещё заблокировано: запись в {@code messages} гарантирует, что оно дождётся показа
     * ({@code .clinerules/01-android-client.md} §1.2). Дедупликация по {@code messageId} нужна
     * потому, что одна рассылка приходит двумя каналами — MQTT (сразу) и опрос (раз в 15 минут).
     *
     * <p><b>Просроченное не показываем.</b> Сервер фильтрует срок, но push мог залежаться в очереди
     * брокера (persistent-сессия хранит сообщения для офлайн-устройства) — тогда объявление
     * «сегодня до 18:00» пришло бы через день.
     *
     * <p>Текст в лог не пишется: только идентификатор и длина
     * ({@code MessageDisplayPolicy.describeForLog}).
     */
    private static void handleAdminMessage(Context context, PushMessage message) {
        try {
            LocalMessage incoming = LocalMessage.fromPayload(message.getPayloadJSON());
            if (incoming == null) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Admin message ignored: incomplete payload");
                return;
            }
            long now = System.currentTimeMillis();
            if (MessageDisplayPolicy.isExpired(incoming.getExpiresAt(), now)) {
                RemoteLogger.log(context, Const.LOG_INFO,
                        "Admin message expired, skipped: messageId=" + incoming.getMessageId());
                return;
            }

            SQLiteDatabase db = DatabaseHelper.instance(context).getWritableDatabase();
            boolean isNew = MessageTable.save(db, incoming);
            RemoteLogger.log(context, Const.LOG_INFO, "Admin message received: "
                    + MessageDisplayPolicy.describeForLog(incoming) + ", new=" + isNew);

            if (isNew) {
                MessageNotifier.publish(context, incoming);
                return;
            }

            // Повторная доставка (MQTT + опрос): не показываем дважды.
            LocalMessage stored = MessageTable.find(db, incoming.getMessageId());
            if (stored == null) {
                return;
            }
            if (stored.getShownAt() == 0) {
                // Показ ещё не состоялся (например, первый push пришёлся на locked-режим) — пробуем снова.
                MessageNotifier.publish(context, stored);
            } else {
                // Показано, но подтверждение могло не уйти (сеть) — повторяем: вызов идемпотентен
                // и закрывает команду, иначе сервер продолжит считать сообщение недоставленным.
                MessageAckSender.send(context, stored, MessageAckRequest.STATUS_DELIVERED);
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Admin message failed: " + e.getMessage());
        }
    }

    /**
     * Можно ли выполнить команду в locked-режиме (Direct Boot), т.е. до разблокировки устройства.
     *
     * <p>Разрешены только команды, не требующие CE-хранилища и внешней памяти:
     * <ul>
     *   <li>{@code reboot} — через {@code DevicePolicyManager.reboot()};</li>
     *   <li>{@code passwordReset} — через {@code resetPasswordWithToken()} (reset-token хранится в DE);</li>
     *   <li>{@code wipeData} — через {@code DevicePolicyManager.wipeData(0)};</li>
     *   <li>{@code permissiveMode} — только локальный broadcast без файловых операций.</li>
     * </ul>
     *
     * <p>Всё остальное (установка/удаление приложений, работа с файлами, запуск приложений,
     * обновление конфигурации) требует CE и откладывается до {@code USER_UNLOCKED}.
     */
    private static boolean isLockedBootSupported(String messageType) {
        if (messageType == null) {
            return false;
        }
        return PushMessage.TYPE_REBOOT.equals(messageType)
                || PushMessage.TYPE_PASSWORD_RESET.equals(messageType)
                || PushMessage.TYPE_WIPE_DATA.equals(messageType)
                || PushMessage.TYPE_PERMISSIVE_MODE.equals(messageType)
                // Сирена (анти-кража, V66): звук не требует CE-хранилища — работает и в locked-режиме.
                || PushMessage.TYPE_PLAY_SIREN.equals(messageType)
                || PushMessage.TYPE_STOP_SIREN.equals(messageType);
    }
}
