package kz.qurity.mdm.launcher.pro;


import android.content.Context;
import android.location.Location;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.db.DatabaseHelper;
import kz.qurity.mdm.launcher.db.LocationTable;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.worker.LocationSenderWorker;

/**
 * Накопление и отправка геолокации.
 *
 * <p>Точка входа — {@link #processLocation(Context, Location, String, int)}: вызывается из
 * колбэка {@code LocationManager} (главный поток). Координата пишется в локальную БД-очередь
 * ({@link LocationTable}), а отправка ставится фоновой задачей
 * {@link LocationSenderWorker#scheduleUpload(Context)} (WorkManager).
 *
 * <p>Ранее отправка выполнялась через {@code AsyncTask.execute(new LocationSenderExternal(...))};
 * мигрировано на WorkManager (Sprint 6, Партия 2). Класс {@code LocationSenderExternal}
 * (декомпилированный synthetic) удалён.
 */
public class LocationSender {
    private static LocationSender instance;
    private long lastLocationTime = 0;

    public static LocationSender getInstance() {
        if (instance == null) {
            instance = new LocationSender();
        }
        return instance;
    }

    public void processLocation(Context context, Location location, String provider, int i) {
        // Вызывается из колбэка LocationManager (главный поток) — исключение здесь уронило бы процесс.
        try {
            if (location.getTime() >= this.lastLocationTime + (((long) i) * 1000)) {
                this.lastLocationTime = location.getTime();
                LocationTable.insert(DatabaseHelper.instance(context).getWritableDatabase(), new LocationTable.Location(location));
                // Фон-отправка через WorkManager (вместо удалённого AsyncTask/LocationSenderExternal)
                LocationSenderWorker.scheduleUpload(context);
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "LocationSender: failed to queue location: " + e.getMessage());
        }
    }
}
