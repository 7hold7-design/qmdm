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
import android.content.Context;

import kz.qurity.mdm.launcher.R;

/**
 * Единый вид диалоговых окон клиента (plan-ui-revamp.md §17).
 *
 * <p><b>Брендовое оформление (2026-12-18).</b> Все диалоги клиента выглядят как окно
 * «Сообщение администратора»: тёмная панель {@code @drawable/bg_dialog} (поверхность
 * {@code @color/brand_surface} + рамка {@code @color/brand_dialog_stroke}), оранжевые
 * заголовки со щитом ({@code @style/DialogTitleText}) и оранжевые кнопки
 * ({@code @style/QmdmPrimaryButton}/{@code QmdmSecondaryButton}). Раньше цвет панели брался
 * из темы, и каждый диалог оформлялся по-своему.
 *
 * <p><b>Почему нужна тема, а не только фон.</b> Фон окна задаётся на само окно, а цвета текста
 * внутри диалога берутся из темы ({@code ?android:textColorPrimary}). Панель теперь всегда
 * тёмная, поэтому в светлой теме текст по умолчанию оказался бы тёмным на тёмном фоне. Отсюда
 * {@link #createBranded(Context)}: диалог создаётся сразу с {@code R.style.QmdmBrandDialog},
 * который задаёт цвета текста/контролов и фон окна. AlertDialog — через перегрузку
 * {@code new AlertDialog.Builder(context, R.style.QmdmBrandDialog)}.
 *
 * <p>Геометрия не меняется: {@code bg_dialog} отдаёт те же внутренние поля
 * ({@code dialog_window_inset}), что и 9-patch темы (16 dp), поэтому положение содержимого
 * диалога сохраняется.
 *
 * <p>{@link #applyRoundedWindow(Dialog)} сохраняется для уже существующих вызовов и для
 * диалогов, созданных «вручную»: повторная установка того же фона безвредна.
 *
 * <p>Тени у окна при этом не будет: прежний 9-patch рисовал её сам, а публичного API «тень окна
 * диалога» на всех поддерживаемых API нет ({@code WindowManager.LayoutParams.elevation} — hidden,
 * {@code adaptTopAppearance} не применяется к диалогам). Окно читается за счёт затемнения фона
 * ({@code dimAmount}) — визуально этого достаточно, и так выглядит большинство Material-диалогов.
 */
public final class DialogStyleHelper {

    private DialogStyleHelper() {
    }

    /**
     * Создаёт диалог в брендовом оформлении клиента: панель с обводкой (следует теме — светлая в
     * светлой теме, тёмная в тёмной), оранжевые заголовки/кнопки, текст, читаемый на панели
     * ({@code R.style.QmdmBrandDialog}).
     *
     * <p>Заменяет {@code new Dialog(context)}: {@code ContextThemeWrapper} диалога наследует тему
     * активности, поэтому без явной темы цвета текста не совпадали бы с поверхностью панели.
     */
    public static Dialog createBranded(Context context) {
        return new Dialog(context, R.style.QmdmBrandDialog);
    }

    /**
     * Создаёт диалог «Сообщение администратора» ({@code R.style.QmdmMessageDialog}): панель ВСЕГДА
     * тёмная со светлым текстом — сообщение должно одинаково выделяться как уведомление в любой теме
     * (единственное окно клиента, не следующее теме; решение владельца 2026-12-19).
     */
    public static Dialog createBrandedMessage(Context context) {
        return new Dialog(context, R.style.QmdmMessageDialog);
    }

    /**
     * Ставит окну СТАНДАРТНЫЙ брендовый фон ({@code @drawable/bg_dialog}) — на случай диалога,
     * созданного без темы {@code QmdmBrandDialog}. Для диалогов из {@link #createBranded(Context)}
     * вызов избыточен (фон уже задан темой), но безвреден.
     *
     * <p><b>Не вызывать для окна «Сообщение администратора»</b> ({@link #createBrandedMessage(Context)}):
     * у него свой постоянный фон {@code @drawable/bg_message_dialog}, а этот метод заменил бы его на
     * тему-зависимый {@code bg_dialog} — в светлой теме сообщение становилось белым, и светлый текст
     * на нём не читался (дефект найден прогоном на устройстве 2026-12-19).
     */
    public static void applyRoundedWindow(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) {
            return;
        }
        dialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog);
    }
}

