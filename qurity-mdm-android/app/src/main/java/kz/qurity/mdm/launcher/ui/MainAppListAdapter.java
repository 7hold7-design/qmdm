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

package kz.qurity.mdm.launcher.ui;

import android.app.Activity;

/**
 * Created by Ivan Lozenko on 21.02.2017.
 */

public class MainAppListAdapter extends BaseAppListAdapter {

    public MainAppListAdapter(Activity parentActivity, OnAppChooseListener appChooseListener, SwitchAdapterListener switchAdapterListener) {
        super(parentActivity, appChooseListener, switchAdapterListener);
        updateShortcuts(parentActivity);
    }

    @Override
    public void updateShortcuts(Activity parentActivity) {
        // Сбрасываем кэш launcher-активностей до пересборки списка,
        // иначе после установки/удаления/обновления приложений
        // могут использоваться устаревшие ResolveInfo.
        invalidateIconCache();

        items = AppShortcutManager.getInstance().getInstalledApps(parentActivity, false);
        initShortcuts();
        notifyDataSetChanged();
    }
}