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