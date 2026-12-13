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

package kz.qurity.mdm.launcher.service;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.helper.MotionStateProvider;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.util.LocationSamplingPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;

public class LocationService extends Service {
    private LocationManager locationManager;

    private static final int NOTIFICATION_ID = 112;
    public static String CHANNEL_ID = LocationService.class.getName();

    public static final String ACTION_UPDATE_GPS = "gps";
    public static final String ACTION_UPDATE_NETWORK = "network";
    public static final String ACTION_STOP = "stop";

    boolean updateViaGps = false;
    boolean started = false;

    // Use different location listeners for GPS and Network
    // Not sure what happens if we share the same listener for both providers
    private LocationListener gpsLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            // Do nothing here: we use getLastKnownLocation() to determine the location!
            //Toast.makeText(LocationService.this, "Location updated from GPS", Toast.LENGTH_SHORT).show();
            RemoteLogger.log(LocationService.this, Const.LOG_VERBOSE, "GPS location update: lat="
                    + location.getLatitude() + ", lon=" + location.getLongitude());
            ProUtils.processLocation(LocationService.this, location, LocationManager.GPS_PROVIDER);
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }

        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        public void onProviderDisabled(String provider) {
        }
    };
    private LocationListener networkLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            // Do nothing here: we use getLastKnownLocation() to determine the location!
            //Toast.makeText(LocationService.this, "Location updated from Network", Toast.LENGTH_SHORT).show();
            RemoteLogger.log(LocationService.this, Const.LOG_VERBOSE, "Network location update: lat="
                    + location.getLatitude() + ", lon=" + location.getLongitude());
            ProUtils.processLocation(LocationService.this, location, LocationManager.NETWORK_PROVIDER);
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }

        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        public void onProviderDisabled(String provider) {
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        locationManager = (LocationManager)this.getSystemService(LOCATION_SERVICE);
    }

    private void startAsForeground() {
        NotificationCompat.Builder builder;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Тихий канал: постоянное уведомление сервиса геолокации не должно «звонить».
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Notification Channel", NotificationManager.IMPORTANCE_LOW);
            channel.setSound(null, null);
            channel.enableVibration(false);
            channel.setShowBadge(false);
            NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            notificationManager.createNotificationChannel(channel);
            builder = new NotificationCompat.Builder(this, CHANNEL_ID);
        } else {
            builder = new NotificationCompat.Builder( this );
        }
        Notification notification = builder
                .setContentTitle(ProUtils.getAppName(this))
                .setTicker(ProUtils.getAppName(this))
                .setContentText( getString( R.string.location_service_text ) )
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setSmallIcon( R.drawable.ic_location_service ).build();

        startForeground(NOTIFICATION_ID, notification );
    }

    private boolean requestLocationUpdates() {
        boolean fineGranted = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED;
        boolean gpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER);
        if (updateViaGps && (!fineGranted || !gpsEnabled)) {
            updateViaGps = false;
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED) {
            // No permission, so give up!
            return false;
        }

        // Настройки сэмплинга из панели («Настройки → Геолокация и трек»). Конфиг может быть ещё
        // не загружен (Direct Boot / до синхронизации) — тогда безопасные значения по умолчанию
        // (60 с, без мин. смещения, сетевой + GPS), совпадающие с прежним поведением.
        ServerConfig config = null;
        try {
            config = SettingsHelper.getInstance(this).getConfig();
        } catch (Exception ignored) {
            // ignore: работаем по значениям по умолчанию
        }
        Integer cfgInterval = config != null ? config.getLocationIntervalSec() : null;
        Integer cfgMinDistance = config != null ? config.getLocationMinDistanceM() : null;
        Boolean cfgGpsOnly = config != null ? config.getGpsOnly() : null;

        boolean networkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        boolean passiveEnabled = locationManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER);
        long intervalMs = LocationSamplingPolicy.intervalSeconds(cfgInterval) * 1000L;
        float minDistance = LocationSamplingPolicy.minDistanceMeters(cfgMinDistance);
        boolean useNetwork = LocationSamplingPolicy.useNetworkProvider(cfgGpsOnly) && networkEnabled;
        boolean useGps = LocationSamplingPolicy.useGpsProvider(updateViaGps, cfgGpsOnly) && fineGranted && gpsEnabled;

        RemoteLogger.log(this, Const.LOG_INFO,
                "Request location updates. network=" + useNetwork + ", gps=" + useGps
                        + ", passive=" + passiveEnabled + ", interval=" + (intervalMs / 1000L)
                        + "s, minDistance=" + minDistance + "m");

        locationManager.removeUpdates(networkLocationListener);
        locationManager.removeUpdates(gpsLocationListener);
        try {
            if (useNetwork) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, intervalMs, minDistance, networkLocationListener);
            }
            if (useGps) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, minDistance, gpsLocationListener);
            }
        } catch (Exception e) {
            // Provider may not exist, so process it friendly
            e.printStackTrace();
            return false;
        }

        if (!useNetwork && !useGps) {
            RemoteLogger.log(this, Const.LOG_WARN, "No location provider requested (gpsOnly/disabled)");
        }
        return true;
    }


    @Override
    public void onDestroy() {
        locationManager.removeUpdates(networkLocationListener);
        locationManager.removeUpdates(gpsLocationListener);
        // Датчик движения нужен только пока работает сервис геолокации (экономия батареи).
        MotionStateProvider.getInstance(this).stop();
        started = false;

        super.onDestroy();
    }


    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent inputIntent, int flags, int startId) {
        boolean legacyGpsFlag = updateViaGps;
        if (inputIntent != null && inputIntent.getAction() != null) {
            // Действие приходит из конфигурации (ServerConfig.requestUpdates) и может быть в любом
            // регистре: панель шлёт «GPS», а константа — «gps». Сравниваем БЕЗ учёта регистра —
            // иначе GPS-провайдер не запрашивался вовсе (только сетевой), и позиции были грубыми,
            // с «улетающими» фиксами и пропусками (найдено на RF8N90KMN9J, 2026-12-07).
            String action = inputIntent.getAction();
            if (ACTION_STOP.equalsIgnoreCase(action)) {
                // Stop service
                started = false;
                stopForeground(true);
                stopSelf();
                return Service.START_NOT_STICKY;
            } else if (ACTION_UPDATE_GPS.equalsIgnoreCase(action)) {
                updateViaGps = true;
            } else {
                updateViaGps = false;
            }
        } else {
            updateViaGps = false;
        }
        if (!started || legacyGpsFlag != updateViaGps) {
            if (!requestLocationUpdates()) {
                // No permissions!
                started = false;
                stopForeground(true);
                stopSelf();
                return Service.START_NOT_STICKY;
            }
        }
        if (!started) {
            startAsForeground();
            started = true;
            // Подписка на акселерометр: признак «стоит/движется» для заморозки координаты
            // (см. MotionQualityPolicy / MotionStateProvider). Без разрешений и без GMS.
            MotionStateProvider.getInstance(this).start();
        }
        return START_STICKY;
    }
}
