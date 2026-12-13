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

import android.app.Dialog;

import kz.qurity.mdm.launcher.R;

/**
 * Единый вид диалоговых окон клиента (plan-ui-revamp.md §17).
 *
 * <p>{@code new Dialog(context)} берёт фон окна из темы — у AppCompat это 9-patch
 * {@code abc_dialog_material_background} с квадратными углами. Метод подменяет фон окна на
 * {@link R.drawable#bg_dialog} (скруглённый прямоугольник). Так как фон задаётся самому окну,
 * а не корневому View разметки, квадратные углы темы не выглядывают из-под скруглённых.
 *
 * <p>Геометрия не меняется: {@code bg_dialog} отдаёт те же внутренние поля ({@code dialog_window_inset}),
 * что и 9-patch темы (16 dp), поэтому положение содержимого диалога сохраняется.
 *
 * <p>Вызывать <b>до</b> {@code show()}. Безопасен к {@code null} и к диалогу без окна.
 *
 * <p>Тени у окна при этом не будет: прежний 9-patch рисовал её сам, а публичного API «тень окна
 * диалога» на всех поддерживаемых API нет ({@code WindowManager.LayoutParams.elevation} — hidden,
 * {@code adaptTopAppearance} не применяется к диалогам). Окно читается за счёт затемнения фона
 * ({@code dimAmount}) — визуально этого достаточно, и так выглядит большинство Material-диалогов.
 */
public final class DialogStyleHelper {

    private DialogStyleHelper() {
    }

    /** Закругляет углы окна диалога (края окна). */
    public static void applyRoundedWindow(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) {
            return;
        }
        dialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog);
    }
}
