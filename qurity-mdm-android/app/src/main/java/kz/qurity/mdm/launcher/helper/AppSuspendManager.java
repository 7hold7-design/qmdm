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

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager.NameNotFoundException;
import android.provider.Settings;
import android.util.Log;

import java.util.LinkedHashSet;
import java.util.Set;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.AppSuspendPolicy;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

/**
 * Отключает (приостанавливает) скрытые приложения под Device Owner — флаг конфигурации
 * {@code suspendHiddenApps} (V59).
 *
 * <p><b>Зачем.</b> {@link AppHideManager} ({@code setApplicationHidden}, V57) убирает приложение
 * с экрана, но <b>не останавливает его процессы</b>: Samsung Daily, Bixby, Samsung Free продолжают
 * работать в фоне (батарея, трафик). {@code setPackagesSuspended} — «отключить по-настоящему»:
 * приложение остаётся установленным (данные сохраняются), но не запускается и не работает в фоне.
 *
 * <p><b>Набор — тот же, что у скрытия</b> ({@link AppSuspendPolicy} → {@code AppHidePolicy}):
 * критичные пакеты (свой пакет, текущий HOME, клавиатура, SystemUI, GSF, «Настройки», установщик,
 * permission controller) не приостанавливаются никогда.
 *
 * <p><b>Обратимость.</b> Список фактически приостановленных пакетов хранится в
 * {@code SharedPreferences} (несекретно). Снятие флага/отметки «скрыть» или удаление приложения из
 * конфигурации возвращает его из приостанова — политика не «залипает» (паттерн отзыва CA, §3a.2).
 *
 * <p><b>Проверка результата.</b> Перед вызовом и после него читается фактическое состояние
 * ({@code isPackageSuspended}): платформа умеет «принять и не применить» без исключения, поэтому
 * расхождение пишется {@code WARN} (тот же урок, что «молчаливый игнор» неизвестного
 * restriction-ключа). Каждый вызов в {@code try/catch}: сбой одного пакета не влияет на остальные
 * и не роняет приложение. Требует Device Owner; API 24+ гарантирован {@code minSdk 24}.
 *
 * <p><b>Пакета нет на устройстве — не сбой.</b> {@code isPackageSuspended} для отсутствующего
 * пакета бросает {@code NameNotFoundException} (AOSP: «@throws NameNotFoundException if the
 * package could not be found»). Это состояние конфигурации (пресет де-блоата, снятый с другой
 * модели/версии One UI), а не отказ политики: такой пакет пропускается и о нём сообщает
 * {@link AppSkipReporter} <b>один раз на изменение</b>. Раньше на этом месте был
 * {@code WARN Failed to suspend application <pkg>: <pkg>} на каждой синхронизации — шум, в котором
 * теряются настоящие сбои (найдено прогоном на `RF8NA0A7SPB`, Android 10, 2026-12-23).
 */
public final class AppSuspendManager {

    private static final String PREFS = "mdm_app_suspend";
    private static final String KEY_SUSPENDED = "suspended_packages";

    private AppSuspendManager() {
        // утилитный класс
    }

    /**
     * Применяет политику приостанова из текущей конфигурации. Идемпотентно: при отсутствии
     * изменений (нет пакетов к приостанову/возврату) ничего не делает и не пишет в лог.
     */
    public static void apply(Context context, ServerConfig config) {
        if (config == null) {
            return;
        }
        if (!Utils.isDeviceOwner(context)) {
            // setPackagesSuspended доступен только Device Owner: не падаем, просто не применяем.
            return;
        }

        String own = context.getPackageName();
        String home = Utils.getDefaultLauncher(context);
        String ime = currentIme(context);
        Set<String> desired = AppSuspendPolicy.desiredSuspended(
                config.getApplications(), config.isSuspendHiddenApps(), own, home, ime);
        Set<String> current = loadSuspended(context);

        Set<String> toSuspend = AppSuspendPolicy.toSuspend(current, desired);
        Set<String> toUnsuspend = AppSuspendPolicy.toUnsuspend(current, desired);
        if (toSuspend.isEmpty() && toUnsuspend.isEmpty()) {
            return;
        }

        DevicePolicyManager dpm =
                (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = LegacyUtils.getAdminComponentName(context);
        if (dpm == null || admin == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "App suspend skipped: device policy unavailable");
            return;
        }

        Set<String> nowSuspended = new LinkedHashSet<>(current);
        Set<String> skipped = new LinkedHashSet<>();
        int suspendedCount = 0;
        int releasedCount = 0;

        for (String pkg : toSuspend) {
            // Состояние читаем ДО вызова — это единственный DO-безопасный способ узнать и
            // «уже приостановлен», и «пакета нет»: getPackageInfo для скрытых пакетов врёт
            // (дефект 2026-12-20), а isPackageSuspended бросает NameNotFoundException, если
            // пакета на устройстве нет (AOSP: «@throws NameNotFoundException if the package
            // could not be found»; найдено прогоном на RF8NA0A7SPB 2026-12-23).
            Boolean before = suspendedState(dpm, admin, pkg);
            if (before == null) {
                // Пакета нет (частый случай: пресет де-блоата снят с другой модели/версии One UI).
                // Это не сбой политики — приостанавливать нечего; сообщаем один раз на изменение.
                skipped.add(pkg);
                continue;
            }
            if (before) {
                // Уже приостановлен (например, учёт потерян при обновлении/переустановке) —
                // восстанавливаем учёт, чтобы политика осталась обратимой.
                nowSuspended.add(pkg);
                RemoteLogger.log(context, Const.LOG_INFO, "Application suspended: " + pkg);
                continue;
            }
            try {
                dpm.setPackagesSuspended(admin, new String[]{pkg}, true);
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Failed to suspend application " + pkg + ": " + e.getMessage());
                continue;
            }
            Boolean after = suspendedState(dpm, admin, pkg);
            if (after == null) {
                skipped.add(pkg);
            } else if (after) {
                nowSuspended.add(pkg);
                suspendedCount++;
                RemoteLogger.log(context, Const.LOG_INFO, "Application suspended: " + pkg);
            } else {
                // Платформа приняла вызов, но пакет не приостановлен («молчаливый игнор») —
                // не должен остаться незамеченным (R5 плана V59).
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Package suspend not applied (setPackagesSuspended): " + pkg);
            }
        }

        for (String pkg : toUnsuspend) {
            Boolean before = suspendedState(dpm, admin, pkg);
            if (before == null) {
                // Пакета больше нет — приостанов снят сам собой. Учёт чистим, иначе запись
                // осталась бы в нём навсегда и повторялась бы на каждой синхронизации.
                nowSuspended.remove(pkg);
                releasedCount++;
                RemoteLogger.log(context, Const.LOG_INFO,
                        "Application unsuspended: " + pkg + " (not installed)");
                continue;
            }
            if (!before) {
                // Уже не приостановлен — приводим учёт в соответствие без вызова платформы.
                nowSuspended.remove(pkg);
                releasedCount++;
                RemoteLogger.log(context, Const.LOG_INFO, "Application unsuspended: " + pkg);
                continue;
            }
            try {
                dpm.setPackagesSuspended(admin, new String[]{pkg}, false);
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Failed to unsuspend application " + pkg + ": " + e.getMessage());
                continue;
            }
            Boolean after = suspendedState(dpm, admin, pkg);
            if (after == null || !after) {
                nowSuspended.remove(pkg);
                releasedCount++;
                RemoteLogger.log(context, Const.LOG_INFO, "Application unsuspended: " + pkg);
            } else {
                // Остался приостановленным: учёт сохраняем, повторим на следующей синхронизации.
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Package unsuspend not applied (setPackagesSuspended): " + pkg);
            }
        }

        saveSuspended(context, nowSuspended);
        // Пропущенные (нет на устройстве) — одним сообщением на изменение (AppSkipReporter).
        AppSkipReporter.report(context, PREFS, skipped, "suspend");
        // Сводка — по фактически применённым (истина после проверки чтением) и только когда
        // действительно что-то изменилось: иначе одинаковые строки шли бы каждую синхронизацию.
        if (suspendedCount > 0 || releasedCount > 0) {
            RemoteLogger.log(context, Const.LOG_INFO,
                    "App suspend policy: suspended=" + suspendedCount + ", released=" + releasedCount
                            + (skipped.isEmpty() ? "" : ", skipped=" + skipped.size()));
        }
    }

    /**
     * Приостановлен ли пакет сейчас: {@code null} — пакета нет на устройстве (это <b>не</b> сбой
     * политики, а состояние конфигурации), {@code true}/{@code false} — ответ платформы.
     *
     * <p>Способ выбран по AOSP: {@code isPackageSuspended} документирован как бросающий
     * {@code NameNotFoundException}, если пакет не найден, и в отличие от {@code getPackageInfo}
     * корректно отвечает для пакетов, скрытых администратором (дефект 2026-12-20).
     */
    private static Boolean suspendedState(DevicePolicyManager dpm, ComponentName admin, String pkg) {
        try {
            return dpm.isPackageSuspended(admin, pkg);
        } catch (NameNotFoundException e) {
            return null;
        } catch (Exception e) {
            // Прочие сбои чтения (SecurityException и т.п.) не считаем «пакета нет»: пусть
            // вызывающий код попробует применить политику обычным путём.
            Log.w(Const.LOG_TAG, "isPackageSuspended failed for " + pkg + ": " + e.getMessage());
            return Boolean.FALSE;
        }
    }

    /** Пакет текущей клавиатуры (из {@code Secure.DEFAULT_INPUT_METHOD}, формат {@code pkg/class}). */
    private static String currentIme(Context context) {
        try {
            String ime = Settings.Secure.getString(
                    context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null && ime.contains("/")) {
                return ime.substring(0, ime.indexOf('/'));
            }
            return ime;
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to read current IME: " + e.getMessage());
            return null;
        }
    }

    private static Set<String> loadSuspended(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_SUSPENDED, "");
        Set<String> set = new LinkedHashSet<>();
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(",")) {
                if (!part.trim().isEmpty()) {
                    set.add(part.trim());
                }
            }
        }
        return set;
    }

    private static void saveSuspended(Context context, Set<String> suspended) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        StringBuilder sb = new StringBuilder();
        for (String pkg : suspended) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(pkg);
        }
        prefs.edit().putString(KEY_SUSPENDED, sb.toString()).apply();
    }
}

