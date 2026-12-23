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

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.view.WindowManager;

import kz.qurity.mdm.launcher.R;

/**
 * Единый вид диалоговых окон клиента (plan-ui-revamp.md §17).
 *
 * <p><b>Единый брендовый стиль диалогов (2026-12-18; тема-зависимый с 2026-12-19).</b> Все диалоги
 * клиента — включая окно «Сообщение администратора» — оформляются одинаково: панель
 * {@code @drawable/bg_dialog} (поверхность {@code @color/brand_surface}, граница
 * {@code @color/mdm_border_subtle}), заголовки/кнопки — брендовые стили
 * ({@code @style/DialogTitleText}, {@code @style/QmdmPrimaryButton}/{@code QmdmSecondaryButton}).
 * Панель и текст СЛЕДУЮТ ТЕМЕ: светлая тема — светлая панель с тёмным текстом, тёмная — тёмная.
 *
 * <p><b>Почему нужна тема, а не только фон.</b> Фон окна задаётся на само окно, а цвета текста
 * внутри диалога берутся из темы ({@code ?android:textColorPrimary}). Поэтому диалог создаётся
 * сразу с {@code R.style.QmdmBrandDialog} — {@link #createBranded(Context)}; AlertDialog — через
 * перегрузку {@code new AlertDialog.Builder(context, R.style.QmdmBrandDialog)}. Если задать фон без
 * темы, в светлой теме текст остался бы светлым на светлой панели (нечитаемо).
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
     * Ставит окну СТАНДАРТНЫЙ брендовый фон ({@code @drawable/bg_dialog}) — на случай диалога,
     * созданного без темы {@code QmdmBrandDialog}. Для диалогов из {@link #createBranded(Context)}
     * вызов избыточен (фон уже задан темой), но безвреден.
     */
    public static void applyRoundedWindow(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) {
            return;
        }
        dialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog);
    }

    /** Доля ширины экрана для окна диалога (85–90 %). */
    private static final float DIALOG_WIDTH_FRACTION = 0.9f;

    /** Потолок ширины окна диалога в dp (планшеты/крупные экраны). */
    private static final int DIALOG_MAX_WIDTH_DP = 380;

    /**
     * Ограничивает ширину окна диалога долей ширины экрана с потолком {@link #DIALOG_MAX_WIDTH_DP} dp
     * (обобщение подхода окна «Сообщение администратора»).
     *
     * <p><b>Вызывать ТОЛЬКО после {@code dialog.show()}.</b> {@code setContentView()}/
     * {@code installDecor()} при показе перезаписывают атрибуты окна, поэтому ширина, назначенная
     * до показа, теряется (проверено на RF8N90KMN9J: окно оставалось ≈210 dp, заголовок и текст
     * переносились по 1–2 слова). Без явной ширины окно диалога на телефоне оказывается уже
     * содержимого — длинный заголовок/подпись кнопки выходят за границы панели.
     */
    public static void applyDialogWidth(Activity activity, Dialog dialog) {
        if (activity == null || dialog == null || dialog.getWindow() == null) {
            return;
        }
        int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
        float density = activity.getResources().getDisplayMetrics().density;
        int maxPx = Math.round(DIALOG_MAX_WIDTH_DP * density);
        int target = Math.min(Math.round(screenWidth * DIALOG_WIDTH_FRACTION), maxPx);
        dialog.getWindow().setLayout(target, WindowManager.LayoutParams.WRAP_CONTENT);
    }
}

