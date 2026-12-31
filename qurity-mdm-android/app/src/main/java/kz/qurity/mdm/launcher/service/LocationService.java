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
import kz.qurity.mdm.launcher.util.LostModePolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;

public class LocationService extends Service {
    private LocationManager locationManager;

    private static final int NOTIFICATION_ID = 112;
    public static String CHANNEL_ID = LocationService.class.getName();

    /**
     * Действие «запрашивать GPS». Каноническое значение живёт в чистом правиле
     * ({@link LocationSamplingPolicy#ACTION_GPS}) — сравнение режима покрыто JVM-тестом.
     */
    public static final String ACTION_UPDATE_GPS = LocationSamplingPolicy.ACTION_GPS;
    public static final String ACTION_UPDATE_NETWORK = "network";
    public static final String ACTION_STOP = "stop";

    boolean updateViaGps = false;
    boolean started = false;

    /**
     * Фактически применённая подписка (интервал / мин. смещение / провайдеры) — база сравнения.
     * Благодаря ей изменение настроек в панели действительно применяется (дефект №52), а «пустые»
     * синхронизации конфигурации больше не «дёргают» провайдеры. Сбрасывается при остановке
     * сервиса и при сбое подписки (тогда следующая попытка переподпишется).
     */
    private LocationSamplingPolicy.Subscription appliedSubscription;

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
            // Раньше здесь не было ни одной записи в лог: сервис молча останавливался, и в панели
            // это выглядело как «геолокация перестала приходить» без причины.
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Location service stopped: no ACCESS_COARSE_LOCATION permission");
            appliedSubscription = null;
            return false;
        }

        // Настройки сэмплинга из панели («Настройки → Геолокация и трек»). Конфиг может быть ещё
        // не загружен (Direct Boot / до синхронизации) — тогда безопасные значения по умолчанию
        // (60 с, без мин. смещения, сетевой + GPS), совпадающие с прежним поведением.
        ServerConfig config = getConfigOrNull();
        Integer cfgInterval = config != null ? config.getLocationIntervalSec() : null;
        Integer cfgMinDistance = config != null ? config.getLocationMinDistanceM() : null;
        Boolean cfgGpsOnly = config != null ? config.getGpsOnly() : null;

        // Режим «Потеряно» (V66): следим чаще (интервал ~10 с) и без заморозки при покое —
        // устройство может лежать, но координаты нужны. Решение принимает чистая LostModePolicy.
        boolean lostMode = LostModePolicy.isActive(config);
        int intervalSec = LostModePolicy.locationIntervalSec(cfgInterval);
        Integer minDistance = cfgMinDistance;
        if (lostMode) {
            // Без мин. смещения: любое движение (и даже покой) должно давать точку.
            minDistance = 0;
        }

        boolean networkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        boolean passiveEnabled = locationManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER);

        // Желаемая подписка: интервал, мин. смещение и провайдеры. Сравниваем её с фактически
        // применённой — поэтому изменение настроек в панели применяется на ближайшей
        // синхронизации (дефект №52), а синхронизация без изменений ничего не переподписывает.
        LocationSamplingPolicy.Subscription desired = LocationSamplingPolicy.desired(
                intervalSec, minDistance, cfgGpsOnly, updateViaGps,
                networkEnabled, gpsEnabled, fineGranted);
        if (LocationSamplingPolicy.same(appliedSubscription, desired)) {
            RemoteLogger.log(this, Const.LOG_VERBOSE,
                    "Location subscription unchanged: network=" + desired.isNetwork()
                            + ", gps=" + desired.isGps() + ", interval=" + desired.getIntervalSec()
                            + "s, minDistance=" + desired.getMinDistanceM() + "m");
            return true;
        }

        long intervalMs = desired.getIntervalSec() * 1000L;
        float minDistanceM = desired.getMinDistanceM();

        RemoteLogger.log(this, Const.LOG_INFO,
                "Request location updates. network=" + desired.isNetwork() + ", gps=" + desired.isGps()
                        + ", passive=" + passiveEnabled + ", interval=" + desired.getIntervalSec()
                        + "s, minDistance=" + minDistanceM + "m");

        locationManager.removeUpdates(networkLocationListener);
        locationManager.removeUpdates(gpsLocationListener);
        try {
            if (desired.isNetwork()) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, intervalMs, minDistanceM, networkLocationListener);
            }
            if (desired.isGps()) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, minDistanceM, gpsLocationListener);
            }
        } catch (Exception e) {
            // Provider may not exist, so process it friendly
            e.printStackTrace();
            appliedSubscription = null;
            return false;
        }
        appliedSubscription = desired;

        if (!desired.isNetwork() && !desired.isGps()) {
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
        // При следующем старте подписка будет восстановлена и сравнена заново.
        appliedSubscription = null;

        super.onDestroy();
    }

    /** Конфигурация устройства либо {@code null}, если она ещё не загружена (Direct Boot / старт). */
    private ServerConfig getConfigOrNull() {
        try {
            return SettingsHelper.getInstance(this).getConfig();
        } catch (Exception ignored) {
            // ignore: работаем по значениям по умолчанию
            return null;
        }
    }


    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent inputIntent, int flags, int startId) {
        // Действие приходит из конфигурации (ServerConfig.requestUpdates) и может быть в любом
        // регистре: панель шлёт «GPS», а константа — «gps». Сравниваем БЕЗ учёта регистра —
        // иначе GPS-провайдер не запрашивался вовсе (только сетевой), и позиции были грубыми,
        // с «улетающими» фиксами и пропусками (найдено на RF8N90KMN9J, 2026-12-07).
        String action = inputIntent != null ? inputIntent.getAction() : null;
        ServerConfig cfg = getConfigOrNull();
        String configured = cfg != null ? cfg.getRequestUpdates() : null;

        // «Стоп» уважаем, когда отслеживание выключено (конфигурация не загружена — как раньше:
        // MainActivity в этом случае присылает ACTION_STOP). Если же конфигурация требует
        // отслеживания, переотданный платформой ACTION_STOP не должен гасить рабочий сервис.
        if (configured == null && ACTION_STOP.equalsIgnoreCase(action)) {
            // Stop service
            started = false;
            appliedSubscription = null;
            stopForeground(true);
            stopSelf();
            return Service.START_NOT_STICKY;
        }
        // Режим (GPS/сеть) берём ИЗ КОНФИГУРАЦИИ, а не из интента: интент не свежий — платформа
        // переотдаёт последний при перезапуске «залипшего» сервиса (START_STICKY), из-за чего
        // прежнее значение «протухало» и GPS не запрашивался (дефект №53: в dumpsys последний
        // интент act=DONOTTRACK, в логе днями «Request location updates … gps=false» при
        // requestUpdates=GPS). Интент остаётся подсказкой, когда конфигурация ещё не загружена
        // (Direct Boot). Регистр не важен: панель шлёт «GPS», константа — «gps» (дефект 2026-12-07).
        updateViaGps = LocationSamplingPolicy.gpsMode(configured, action);

        // Переподписка решается внутри requestLocationUpdates(): сравниваются желаемые параметры
        // (интервал, мин. смещение, провайдеры) с фактически применёнными (дефект №52). Раньше
        // сравнение шло только по режиму GPS, поэтому смена interval/minDistance в панели не
        // применялась до изменения действия.
        if (!requestLocationUpdates()) {
            // No permissions!
            started = false;
            stopForeground(true);
            stopSelf();
            return Service.START_NOT_STICKY;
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
