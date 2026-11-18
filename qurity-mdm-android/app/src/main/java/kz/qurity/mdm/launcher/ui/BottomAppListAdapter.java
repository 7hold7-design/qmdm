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

package kz.qurity.mdm.launcher.ui;

import android.app.Activity;
import android.view.LayoutInflater;

public class BottomAppListAdapter extends BaseAppListAdapter {
    private LayoutInflater layoutInflater;


    public BottomAppListAdapter(Activity parentActivity, OnAppChooseListener appChooseListener, SwitchAdapterListener switchAdapterListener) {
        super(parentActivity, appChooseListener, switchAdapterListener);
        updateShortcuts(parentActivity);
    }

    @Override
    public void updateShortcuts(Activity parentActivity) {
        // Сбрасываем кэш launcher-активностей до пересборки списка,
        // иначе после установки/удаления/обновления приложений
        // могут использоваться устаревшие ResolveInfo.
        invalidateIconCache();

        items = AppShortcutManager.getInstance().getInstalledApps(parentActivity, true);
        initShortcuts();
        notifyDataSetChanged();
    }
}