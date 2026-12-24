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

package kz.qurity.mdm.launcher.util;

import android.content.Context;
import android.util.Log;
import android.widget.Toast;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;

/**
 * Тост «Доступ запрещён» — <b>стандартный системный тост</b> (запрос владельца, 2026-12-24).
 *
 * <p>Раньше использовался брендовый кастомный тост (крупный логотип-щит + красный текст,
 * {@code Toast.setView}). От него отказались по двум причинам:
 * <ul>
 *   <li><b>Android 11+ блокирует кастомные тосты</b> от пакета, который в момент показа
 *       <b>не в foreground</b> ({@code NotificationService: Blocking custom toast … due to package
 *       not in the foreground}). В «блокирующем» сценарии accessibility-сервис как раз не foreground —
 *       тост со щитом <b>не показывался вовсе</b> (дефект на Android 12, найден прогоном 2026-12-24);</li>
 *   <li>логотип в стандартном тосте заменить нельзя, поэтому владелец попросил <b>убрать его</b> и
 *       вернуться к системному тосту.</li>
 * </ul>
 *
 * <p><b>Почему стандартный тост надёжнее.</b> Ограничение Android 11 касается <b>только</b> кастомных
 * тостов; системный текстовый тост ({@code Toast.makeText}) показывается всегда, независимо от того,
 * в foreground приложение или нет. Поэтому никаких проверок foreground и поднятия активити здесь не
 * требуется.
 *
 * <p><b>Формат текста.</b> Тост — простой системный текст без центрирующих пробелов и переносов
 * (запрос владельца, 2026-12-24): <code>«⚠️ Доступ запрещён к &lt;пакет&gt;»</code>. Эмодзи
 * предупреждения (⚠️) в строке сохранён, остальное — обычный текст.
 */
public final class BlockedAppToast {

    private BlockedAppToast() {
        // утилитный класс
    }

    /**
     * Показать стандартный тост о запрете доступа к приложению. Имя пакета в текст НЕ подставляется
     * (запрос владельца, 2026-12-24): пользователю показывается общая формулировка
     * «⚠️ Доступ к приложению запрещён». Сбой показа не бросается наружу — блокировка важнее косметики
     * (пишем {@code WARN} и продолжаем). Должно вызываться из main-thread.
     */
    public static void show(Context context) {
        if (context == null) {
            return;
        }
        final String message = context.getString(R.string.access_to_app_denied);
        try {
            Toast.makeText(context.getApplicationContext(), message, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            // Показ тоста практически не падает, но глотать исключение молча нельзя (§2.5 01-android-client).
            Log.w(Const.LOG_TAG, "Failed to show blocked-app toast: " + e.getMessage());
        }
    }
}

