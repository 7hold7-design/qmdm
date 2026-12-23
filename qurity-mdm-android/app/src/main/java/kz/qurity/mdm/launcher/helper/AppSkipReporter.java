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

import android.content.Context;
import android.content.SharedPreferences;

import java.util.LinkedHashSet;
import java.util.Set;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.util.AppHidePolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;

/**
 * Сообщает о пакетах, которых <b>нет на устройстве</b>, — по одному разу на изменение.
 *
 * <p><b>Зачем отдельный класс.</b> Пресеты де-блоата (`plan-samsung-debloat.md`, §11.2/§12)
 * составляются на парк, а не на конкретную модель: в конфигурации устройства легко оказываются
 * пакеты, которых на этой модели (или этой версии Android) не существует — например,
 * `com.samsung.android.cmfa.framework` есть не на всех сборках One UI. Для таких пакетов
 * политики скрытия/приостанова не применимы: скрывать и приостанавливать нечего.
 *
 * <p><b>Почему не «просто WARN».</b> Набор не меняется между синхронизациями, поэтому «сообщить
 * каждый раз» означает поток одинаковых `WARN` в журнале устройства (96 раз в сутки на 2 пакета),
 * в котором теряются настоящие сбои. Здесь сообщение пишется один раз, пока набор пропущенных
 * пакетов не изменится (пакет установили/удалили из конфигурации) — сравнение делает чистая
 * {@link AppHidePolicy#newlyReported(Set, Set)}.
 *
 * <p><b>Уровень — `WARN` осознанно:</b> расхождение конфигурации с реальностью админ должен
 * заметить (пресет поправить), но увидит он его один раз, а не на каждой синхронизации.
 *
 * <p>Учёт ведётся в тех же `SharedPreferences`, что и учёт политики (ключ `skipped_packages`),
 * и содержит только имена пакетов — секретов нет.
 */
public final class AppSkipReporter {

    /** Ключ в prefs политики: пакеты, о которых уже сообщали как об отсутствующих. */
    private static final String KEY_SKIPPED = "skipped_packages";

    private AppSkipReporter() {
        // утилитный класс
    }

    /**
     * Пишет {@code WARN} о пропущенных пакетах — только о тех, о которых ещё не сообщали, и
     * запоминает текущий набор (чтобы не повторяться до изменения).
     *
     * @param prefsName  имя `SharedPreferences`-файла политики ({@code mdm_app_hide}/
     *                   {@code mdm_app_suspend}) — учёт пропусков хранится рядом с ним
     * @param skippedNow пакеты, пропущенные в текущем проходе ({@code null} трактуется как пусто)
     * @param action     действие для текста сообщения: {@code hide}|{@code suspend}
     *                   (формулировка сохранена как была: `App hide skipped (not installed): <pkg>`)
     */
    public static void report(Context context, String prefsName, Set<String> skippedNow, String action) {
        if (context == null || prefsName == null) {
            return;
        }
        Set<String> skipped = skippedNow != null ? skippedNow : new LinkedHashSet<String>();
        Set<String> reported = load(context, prefsName);
        for (String pkg : AppHidePolicy.newlyReported(reported, skipped)) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "App " + action + " skipped (not installed): " + pkg);
        }
        save(context, prefsName, skipped);
    }

    private static Set<String> load(Context context, String prefsName) {
        SharedPreferences prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_SKIPPED, "");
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

    private static void save(Context context, String prefsName, Set<String> skipped) {
        SharedPreferences prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        StringBuilder sb = new StringBuilder();
        for (String pkg : skipped) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(pkg);
        }
        prefs.edit().putString(KEY_SKIPPED, sb.toString()).apply();
    }
}
