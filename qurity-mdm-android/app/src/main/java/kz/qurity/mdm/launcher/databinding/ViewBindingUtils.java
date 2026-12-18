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

package kz.qurity.mdm.launcher.databinding;

import androidx.databinding.BindingAdapter;
import android.view.View;

public class ViewBindingUtils {

    @BindingAdapter( { "boolToVisible" } )
    public static void boolToVisible( View view, boolean boolToVisible ) {
        view.setVisibility( boolToVisible ? View.VISIBLE : View.GONE );
    }

    @BindingAdapter( { "boolToDisable" } )
    public static void boolToDisable( View view, boolean boolToDisable ) {
        view.setEnabled( !boolToDisable );
    }

    /**
     * Видимость по непустой строке (экран обновления, plan-ui-revamp.md §19): поясняющий текст
     * под заголовком появляется только когда есть что пояснить (например, имя приложения).
     * Пустая строка и {@code null} скрывают вьюху — иначе пустой TextView занимал бы строку.
     */
    @BindingAdapter( { "textToVisible" } )
    public static void textToVisible( View view, String text ) {
        view.setVisibility( text == null || text.trim().isEmpty() ? View.GONE : View.VISIBLE );
    }

}
