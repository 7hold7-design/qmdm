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

package kz.qurity.mdm.launcher.pro.worker;


import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.location.GpsSatellite;
import android.location.GpsStatus;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;
import android.telephony.CarrierConfigManager;
import android.telephony.CellInfo;
import android.telephony.CellInfoGsm;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoWcdma;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.text.format.Formatter;
import android.util.Log;
import android.widget.Toast;

import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ListenableWorker;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.db.DatabaseHelper;
import kz.qurity.mdm.launcher.db.InfoHistoryTable;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.DetailedInfo;
import kz.qurity.mdm.launcher.json.DetailedInfoConfig;
import kz.qurity.mdm.launcher.json.DetailedInfoConfigResponse;
import kz.qurity.mdm.launcher.json.DeviceInfo;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.ui.MainActivity;
import kz.qurity.mdm.launcher.util.DeviceInfoProvider;
import kz.qurity.mdm.launcher.util.LocalIpPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.ResponseUtils;
import kz.qurity.mdm.launcher.util.StorageHelper;
import kz.qurity.mdm.launcher.util.Utils;
import kz.qurity.mdm.launcher.worker.LocationSenderWorker;
import kz.qurity.mdm.launcher.worker.PushNotificationWorker;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.ResponseBody;
import retrofit2.Response;
/**
 * These functions are available in Pro-version only
 * In a free version, the class contains stubs
 */
public class DetailedInfoWorker extends Worker {
 //   public static void schedule(Context context) {
        // stub
 //   }

 //   public static void requestConfigUpdate(Context context) {
        // stub
 //   }
 private static final boolean DEBUG = false;
    public static final int FIRE_PERIOD_MINS = 15;
    private static final String WORK_TAG_PERIODIC = "kz.qurity.mdm.launcher.WORK_TAG_INFO_PERIODIC";
    private Context context;
    private long lastQueryTimestamp;
    private SettingsHelper settingsHelper;

    public static class Config {
        private static Config _instance;
        private DetailedInfoConfig config;
        private boolean needQueryConfig = true;

        private Config() {
        }

        public static Config instance() {
            if (_instance == null) {
                _instance = new Config();
            }
            return _instance;
        }

        public synchronized boolean isNeedQueryConfig() {
            return this.needQueryConfig;
        }

        public synchronized void setNeedQueryConfig(boolean z) {
            Log.d(Const.LOG_TAG, "DetailedInfo: needQueryConfig=" + z);
            this.needQueryConfig = z;
        }

        public synchronized DetailedInfoConfig getConfig() {
            return this.config;
        }

        public synchronized void setConfig(DetailedInfoConfig detailedInfoConfig) {
            this.config = detailedInfoConfig;
        }

        public int load(Context context) {
            Response<DetailedInfoConfigResponse> response;
            SettingsHelper instance = SettingsHelper.getInstance(context);
            ServerService serverServiceInstance = ServerServiceKeeper.getServerServiceInstance(context);
            ServerService secondaryServerServiceInstance = ServerServiceKeeper.getSecondaryServerServiceInstance(context);
            try {
                response = serverServiceInstance.getDetailedInfoConfig(instance.getServerProject(), instance.getDeviceId()).execute();
            } catch (Exception e) {
                RemoteLogger.log(context, 4, "DetailedInfo: exception while loading config: " + e.getMessage());
                e.printStackTrace();
                response = null;
            }
            if (response == null) {
                try {
                    response = secondaryServerServiceInstance.getDetailedInfoConfig(instance.getServerProject(), instance.getDeviceId()).execute();
                } catch (Exception e2) {
                    RemoteLogger.log(context, 4, "DetailedInfo: exception while loading config: " + e2.getMessage());
                    e2.printStackTrace();
                    return 2;
                }
            }
            DetailedInfoConfigResponse body = ResponseUtils.body(response);
            if (body == null || !Const.STATUS_OK.equals(body.getStatus()) || body.getData() == null) {
                return 1;
            }
            setConfig(body.getData());
            RemoteLogger.log(context, 4, "DetailedInfo: config loaded, sendData=" + this.config.getSendData() + ", interval=" + this.config.getIntervalMins());
            return 0;
        }
    }

    public static void schedule(Context paramContext) {
        PeriodicWorkRequest periodicWorkRequest = (PeriodicWorkRequest)((PeriodicWorkRequest.Builder)(new PeriodicWorkRequest.Builder(DetailedInfoWorker.class, 15L, TimeUnit.MINUTES)).addTag("kz.qurity.mdm.launcher")).build();
        WorkManager.getInstance(paramContext.getApplicationContext()).enqueueUniquePeriodicWork("kz.qurity.mdm.launcher.WORK_TAG_INFO_PERIODIC", ExistingPeriodicWorkPolicy.REPLACE, periodicWorkRequest);
        RemoteLogger.log(paramContext, 4, "DetailedInfo: work enqueued, interval 15 min");
   //     RemoteLogger.log(context, Const.LOG_DEBUG, "DetailedInfo: work enqueued, interval " + FIRE_PERIOD_MINS + " min");
  //      PeriodicWorkRequest queryRequest =
  //              new PeriodicWorkRequest.Builder(DetailedInfoWorker.class, FIRE_PERIOD_MINS, TimeUnit.MINUTES)
  //                      .addTag(Const.WORK_TAG_COMMON)
  //                      .setInitialDelay(FIRE_PERIOD_MINS, TimeUnit.MINUTES)
  //                      .build();
  //      WorkManager.getInstance(context.getApplicationContext()).enqueueUniquePeriodicWork(WORK_TAG_PERIODIC, ExistingPeriodicWorkPolicy.REPLACE, queryRequest);
    }

    public static void requestConfigUpdate(Context context2) {
        Config.instance().setNeedQueryConfig(true);
        RemoteLogger.log(context2, 4, "DetailedInfo: request for config update");
    }

    public DetailedInfoWorker(Context context2, WorkerParameters workerParameters) {
        super(context2, workerParameters);
        this.context = context2;
        this.settingsHelper = SettingsHelper.getInstance(context2);
    }

    public ListenableWorker.Result doWork() {
        // Direct Boot: до разблокировки CE-хранилище (внешняя память, БД) недоступно.
        if (!StorageHelper.isUserUnlocked(this.context)) {
            return ListenableWorker.Result.success();
        }
        LocationSenderWorker.sendPendingLocations(this.context);
        SettingsHelper settingsHelper2 = this.settingsHelper;
        if (settingsHelper2 == null || settingsHelper2.getConfig() == null) {
            RemoteLogger.log(this.context, 4, "DetailedInfo: config not initialized!");
            return ListenableWorker.Result.failure();
        }
        if (Config.instance().isNeedQueryConfig()) {
            int load = Config.instance().load(this.context);
            if (load != 2) {
                Config.instance().setNeedQueryConfig(false);
            }
            if (load != 0) {
                RemoteLogger.log(this.context, 4, "DetailedInfo: failed to load config!");
                return ListenableWorker.Result.failure();
            }
        }
        DetailedInfoConfig config = Config.instance().getConfig();
        if (config == null || config.getSendData() == null || !config.getSendData().booleanValue()) {
            RemoteLogger.log(this.context, 5, "DetailedInfo: no need to send data");
            return ListenableWorker.Result.success();
        }
        long currentTimeMillis = System.currentTimeMillis();
        if (currentTimeMillis >= this.lastQueryTimestamp + (((long) config.getIntervalMins().intValue()) * 60000)) {
            DetailedInfo collectInfo = collectInfo();
            if (collectInfo != null) {
                Context context2 = this.context;
                RemoteLogger.log(context2, 5, "DetailedInfo: info collected for timestamp " + collectInfo.getTs());
                InfoHistoryTable.insert(DatabaseHelper.instance(this.context).getWritableDatabase(), collectInfo);
            }
            this.lastQueryTimestamp = currentTimeMillis;
        }
        if (uploadData()) {
            RemoteLogger.log(this.context, 5, "DetailedInfo: data uploaded to server");
            return ListenableWorker.Result.success();
        }
        RemoteLogger.log(this.context, 4, "DetailedInfo: failed to upload data to server!");
        return ListenableWorker.Result.failure();
    }


    private DetailedInfo collectInfo() {
        Context context = this.context;
        boolean bool = false;
        DeviceInfo deviceInfo = DeviceInfoProvider.getDeviceInfo(context, false, false);
        DetailedInfo detailedInfo = new DetailedInfo();
        detailedInfo.setTs(System.currentTimeMillis());
        DetailedInfo.Device device = new DetailedInfo.Device();
        detailedInfo.setDevice(device);
        device.setBatteryLevel(Integer.valueOf(deviceInfo.getBatteryLevel()));
        // device.setBatteryCharging(deviceInfo.isBatteryCharging());
        device.setBatteryCharging(deviceInfo.getBatteryCharging());
        try {
            device.setIp(SettingsHelper.getInstance(this.context).getExternalIp());
        } catch (Exception exception) {
        }
        device.setMobileData(Boolean.valueOf(Utils.isMobileDataEnabled(this.context)));
        try {
            device.setKeyguard(Boolean.valueOf(((KeyguardManager) this.context.getSystemService(Context.KEYGUARD_SERVICE)).inKeyguardRestrictedInputMode()));
        } catch (Exception exception) {
        }
        try {
            device.setBluetooth(Boolean.valueOf(BluetoothAdapter.getDefaultAdapter().isEnabled()));

        } catch (Exception exception) {
        }
        try {
            device.setRingVolume(Integer.valueOf(((AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE)).getStreamVolume(2)));
        } catch (Exception exception) {
        }
        try {
            int i = Build.VERSION.SDK_INT;
            if (i >= 17) {
                i = Settings.Global.getInt(this.context.getContentResolver(), "usb_mass_storage_enabled", 0);
            } else {
                i = Settings.Secure.getInt(this.context.getContentResolver(), "usb_mass_storage_enabled", 0);
            }
            if (i != 0)
                bool = true;
            device.setUsbStorage(Boolean.valueOf(bool));
        } catch (Exception exception) {
        }
        try {
            ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
            // this();
            ((ActivityManager) this.context.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(memoryInfo);
            device.setMemoryTotal(Integer.valueOf((int) (memoryInfo.totalMem / 1048576L)));
            device.setMemoryAvailable(Integer.valueOf((int) (memoryInfo.availMem / 1048576L)));
        } catch (Exception exception) {
        }
       // return null;
        updateWifiInfo(detailedInfo);
        updateGpsInfo(detailedInfo);
        updateMobileInfo(detailedInfo);

        return detailedInfo;

    }
    /**
     * GPS-часть снимка detailed info.
     *
     * <p>{@code @SuppressLint("MissingPermission")}: Device Owner, разрешения выдаются при
     * provisioning; вызовы уже в try/catch (при отсутствии разрешения метрика просто не
     * заполняется — падения нет). См. adr-009-appsec-hardening.md §6.
     */
    @SuppressLint("MissingPermission")
    private void updateGpsInfo(DetailedInfo detailedInfo){
        LocationManager lm = (LocationManager) this.context.getSystemService(Context.LOCATION_SERVICE);

        if (lm.isProviderEnabled("gps")) {

            detailedInfo.getDevice().setGps(true);
            try {
                DetailedInfo.Gps gps = new DetailedInfo.Gps();

                Location location = null;
                location = lm.getLastKnownLocation("gps");
                if (null == location)
                    location = lm.getLastKnownLocation("network");
                double latitude = location.getLatitude();
                //detailedInfo.getGps().setLat(latitude);
                gps.setLat(latitude);
                double altitude =location.getAltitude();
                gps.setAlt(altitude);
                double bearing = location.getBearing();
                gps.setCourse(bearing);
                gps.setState("lost");
                double longitude = location.getLongitude();
                gps.setLon(longitude);
                //detailedInfo.getGps().setLon(longitude);
                double speed = location.getSpeed(); //spedd in meter/minute
                speed = (speed * 3600) / 1000;
                gps.setSpeed(speed);
                //detailedInfo.getGps().setSpeed(speed);
                detailedInfo.setGps(gps);
                // Toast.makeText(MainActivity.class.newInstance(), "Current speed:" + location.getSpeed(),Toast.LENGTH_SHORT).show();
            }catch (Exception unused) {
            }
        }else {
            detailedInfo.getDevice().setGps(false);
        }

    }
    private void updateWifiInfo(DetailedInfo detailedInfo) {
        WifiManager wifiManager = (WifiManager) this.context.getSystemService(Context.WIFI_SERVICE);
        if (wifiManager.isWifiEnabled()) {
            detailedInfo.getDevice().setWifi(true);
            try {
                WifiInfo connectionInfo = wifiManager.getConnectionInfo();
                if (connectionInfo != null) {
                    DetailedInfo.Wifi wifi = new DetailedInfo.Wifi();
                    wifi.setRssi(Integer.valueOf(connectionInfo.getRssi()));
                    wifi.setSsid(connectionInfo.getSSID());
                    wifiManager.getScanResults();
                    Iterator<WifiConfiguration> it = wifiManager.getConfiguredNetworks().iterator();
                    while (true) {
                        if (!it.hasNext()) {
                            break;
                        }
                        WifiConfiguration next = it.next();
                        if (connectionInfo.getSSID().equals(next.SSID)) {
                            wifi.setSecurity(getProtocols(next));
                            break;
                        }
                    }
                    switch (AnonymousClass1.$SwitchMap$android$net$wifi$SupplicantState[connectionInfo.getSupplicantState().ordinal()]) {
                        case 1:
                            wifi.setState("connected");
                            break;
                        case 2:
                        case 3:
                        case 4:
                            wifi.setState(Const.WIFI_STATE_FAILED);
                            break;
                        case 5:
                            wifi.setState("inactive");
                            break;
                        case 6:
                        case 7:
                            wifi.setState("disconnected");
                            break;
                        case 8:
                            wifi.setState(Const.WIFI_STATE_SCANNING);
                            break;
                        default:
                            wifi.setState(Const.WIFI_STATE_CONNECTING);
                            break;
                    }
                    wifi.setIp(Formatter.formatIpAddress(connectionInfo.getIpAddress()));
                    try {
                        long currentTimeMillis = System.currentTimeMillis();
                        NetworkStats.Bucket querySummaryForDevice = ((NetworkStatsManager) getApplicationContext().getSystemService(Context.NETWORK_STATS_SERVICE)).querySummaryForDevice(1, "", currentTimeMillis - ((long) (Config.instance().getConfig().getIntervalMins().intValue() * 60000)), currentTimeMillis);
                        wifi.setRx(Long.valueOf(querySummaryForDevice.getRxBytes()));
                        wifi.setTx(Long.valueOf(querySummaryForDevice.getTxBytes()));
                    } catch (Exception unused) {
                    }
                    detailedInfo.setWifi(wifi);
                }
            } catch (SecurityException e) {
                e.printStackTrace();
            }
        } else {
            detailedInfo.getDevice().setWifi(false);
        }
    }
    public static /* synthetic */ class AnonymousClass1 {
        static final /* synthetic */ int[] $SwitchMap$android$net$wifi$SupplicantState;

        static {
            int[] iArr = new int[SupplicantState.values().length];
            $SwitchMap$android$net$wifi$SupplicantState = iArr;
            try {
                iArr[SupplicantState.COMPLETED.ordinal()] = 1;
            } catch (NoSuchFieldError unused) {
            }
            try {
                $SwitchMap$android$net$wifi$SupplicantState[SupplicantState.INTERFACE_DISABLED.ordinal()] = 2;
            } catch (NoSuchFieldError unused2) {
            }
            try {
                $SwitchMap$android$net$wifi$SupplicantState[SupplicantState.UNINITIALIZED.ordinal()] = 3;
            } catch (NoSuchFieldError unused3) {
            }
            try {
                $SwitchMap$android$net$wifi$SupplicantState[SupplicantState.INVALID.ordinal()] = 4;
            } catch (NoSuchFieldError unused4) {
            }
            try {
                $SwitchMap$android$net$wifi$SupplicantState[SupplicantState.INACTIVE.ordinal()] = 5;
            } catch (NoSuchFieldError unused5) {
            }
            try {
                $SwitchMap$android$net$wifi$SupplicantState[SupplicantState.DORMANT.ordinal()] = 6;
            } catch (NoSuchFieldError unused6) {
            }
            try {
                $SwitchMap$android$net$wifi$SupplicantState[SupplicantState.DISCONNECTED.ordinal()] = 7;
            } catch (NoSuchFieldError unused7) {
            }
            try {
                $SwitchMap$android$net$wifi$SupplicantState[SupplicantState.SCANNING.ordinal()] = 8;
            } catch (NoSuchFieldError unused8) {
            }
        }
    }


    private void updateMobileInfo(DetailedInfo detailedInfo) {
        updateMobileInfoThroughSubscriptionManager(detailedInfo);
    }

    // minSdk = 24: гвардов ниже Android 7 больше нет; @SuppressLint оставлен для вызовов выше minSdk.
    // MissingPermission: Device Owner, разрешения выдаются при provisioning (см. adr-009 §6).
    @SuppressLint({"NewApi", "MissingPermission"})
    private void updateMobileInfoThroughSubscriptionManager(DetailedInfo detailedInfo) {
        List<CellInfo> list;
        String str;
        int i;
        DetailedInfo detailedInfo2 = detailedInfo;
        TelephonyManager telephonyManager = (TelephonyManager) this.context.getSystemService(Context.TELEPHONY_SERVICE);
        try {
            list = telephonyManager.getAllCellInfo();
        } catch (Exception e) {
            e.printStackTrace();
            list = null;
        }
        SubscriptionManager from = SubscriptionManager.from(this.context);
        int defaultDataSubscriptionId = SubscriptionManager.getDefaultDataSubscriptionId();
        // Локальный IP мобильного соединения (см. LocalIpPolicy): панель показывает его в блоке
        // «Мобильная связь». Если активна не сотовая сеть — не подставляем, иначе администратор
        // увидит Wi-Fi-адрес в мобильной строке.
        String localMobileIp = resolveLocalMobileIp();
        List<SubscriptionInfo> activeSubscriptionInfoList = from.getActiveSubscriptionInfoList();
        if (activeSubscriptionInfoList != null) {
            ArrayList arrayList = new ArrayList();
            for (SubscriptionInfo next : activeSubscriptionInfoList) {
                DetailedInfo.Mobile mobile = new DetailedInfo.Mobile();
                mobile.setCarrier(next.getCarrierName() != null ? next.getCarrierName().toString() : "");
                mobile.setNumber(next.getNumber());
   //                                         try {
   //                 str = (String) Class.forName("android.telephony.TelephonyManager").getMethod("getSubscriberId", new Class[]{Integer.TYPE}).invoke(telephonyManager, new Object[]{Integer.valueOf(next.getSubscriptionId())});
   //             } catch (Exception e2) {
   //                 e2.printStackTrace();
   //                 str = null;
   //             }
                int subId = next.getSubscriptionId();
                str = String.valueOf(subId);
                mobile.setImsi(str);
                if (list != null) {
                    updateRssiByCellInfo(mobile, list, next.getMcc(), next.getMnc());
                }
                if (next.getSubscriptionId() == defaultDataSubscriptionId) {
                    mobile.setData(true);
                    // IP есть только у подписки, через которую идёт передача данных.
                    if (localMobileIp != null) {
                        mobile.setIp(localMobileIp);
                    }
                }
                if (Build.VERSION.SDK_INT >= 26) {
                    i = telephonyManager.getSimState(next.getSimSlotIndex());
                } else {
                    i = arrayList.size() == 0 ? telephonyManager.getSimState() : -1;
                }
                mobile.setSimState(getSimStateString(i));
                try {
                    long currentTimeMillis = System.currentTimeMillis();
                    NetworkStats.Bucket querySummaryForDevice = ((NetworkStatsManager) getApplicationContext().getSystemService(Context.NETWORK_STATS_SERVICE)).querySummaryForDevice(0, str, currentTimeMillis - ((long) (Config.instance().getConfig().getIntervalMins().intValue() * 60000)), currentTimeMillis);
                    mobile.setRx(Long.valueOf(querySummaryForDevice.getRxBytes()));
                    mobile.setTx(Long.valueOf(querySummaryForDevice.getTxBytes()));
                } catch (Exception unused) {
                }
                arrayList.add(mobile);
            }
            if (arrayList.size() > 0) {
                detailedInfo2.setMobile((DetailedInfo.Mobile) arrayList.get(0));
            }
            if (arrayList.size() > 1) {
                detailedInfo2.setMobile2((DetailedInfo.Mobile) arrayList.get(1));
            }
        }
    }



    /**
     * Локальный IPv4 мобильного соединения или {@code null}, если его нет.
     *
     * <p>Сначала «правильный» путь: активная сеть и её свойства. Если активная сеть — не сотовая,
     * возвращаем {@code null}: в поле «Мобильная связь» нельзя показывать Wi-Fi-адрес. Если
     * платформенный путь недоступен или адреса не дал — перебираем интерфейсы (rmnet, ccmni, pdp)
     * через {@link LocalIpPolicy}. Сбои не должны ломать сборку снимка — как и в соседних блоках.
     */
    @SuppressLint("NewApi")
    private String resolveLocalMobileIp() {
        try {
            android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) this.context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                android.net.Network active = cm.getActiveNetwork();
                if (active != null) {
                    android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                    if (caps != null && !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        // Активна другая сеть (Wi-Fi/Ethernet) — мобильный IP не подставляем.
                        return null;
                    }
                    android.net.LinkProperties linkProperties = cm.getLinkProperties(active);
                    if (linkProperties != null) {
                        for (android.net.LinkAddress linkAddress : linkProperties.getLinkAddresses()) {
                            if (linkAddress != null && LocalIpPolicy.isUsableIpv4(linkAddress.getAddress())) {
                                return linkAddress.getAddress().getHostAddress();
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.d(Const.LOG_TAG, "DetailedInfo: cellular IP via ConnectivityManager failed: " + e.getMessage());
        }
        try {
            List<LocalIpPolicy.Candidate> candidates = new ArrayList<LocalIpPolicy.Candidate>();
            for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (networkInterface == null) {
                    continue;
                }
                for (InetAddress inetAddress : Collections.list(networkInterface.getInetAddresses())) {
                    candidates.add(new LocalIpPolicy.Candidate(networkInterface.getName(), inetAddress));
                }
            }
            return LocalIpPolicy.pickMobileIpv4(candidates);
        } catch (Exception e) {
            Log.d(Const.LOG_TAG, "DetailedInfo: cellular IP via interfaces failed: " + e.getMessage());
            return null;
        }
    }

    private String getSimStateString(int i) {
        String[] strArr = {"unknown", Const.MOBILE_SIMSTATE_ABSENT, Const.MOBILE_SIMSTATE_PIN_REQUIRED, Const.MOBILE_SIMSTATE_PUK_REQUIRED, Const.MOBILE_SIMSTATE_LOCKED, Const.MOBILE_SIMSTATE_READY, Const.MOBILE_SIMSTATE_NOT_READY, Const.MOBILE_SIMSTATE_DISABLED, "error", Const.MOBILE_SIMSTATE_RESTRICTED};
        if (i < 0 || i >= 10) {
            return null;
        }
        return strArr[i];
    }
    public static String getIPAddress(boolean z) {
        try {
            for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress inetAddress : Collections.list(networkInterface.getInetAddresses())) {
                    if (!inetAddress.isLoopbackAddress()) {
                        String hostAddress = inetAddress.getHostAddress();
                        boolean z2 = hostAddress.indexOf(58) < 0;
                        if (z) {
                            if (z2) {
                                return hostAddress;
                            }
                        } else if (!z2) {
                            int indexOf = hostAddress.indexOf(37);
                            return indexOf < 0 ? hostAddress.toUpperCase() : hostAddress.substring(0, indexOf).toUpperCase();
                        }
                    }
                }
            }
            return null;
        } catch (Exception unused) {
            return null;
        }
    }

    public static String getIPAddress2(boolean paramBoolean) {
        try {
            Iterator<NetworkInterface> iterator = Collections.<NetworkInterface>list(NetworkInterface.getNetworkInterfaces()).iterator();
            while (iterator.hasNext()) {
                for (InetAddress inetAddress : Collections.<InetAddress>list(((NetworkInterface)iterator.next()).getInetAddresses())) {
                    if (!inetAddress.isLoopbackAddress()) {
                        int i;
                        String str = inetAddress.getHostAddress();
                        if (str.indexOf(':') < 0) {
                            i = 1;
                        } else {
                            i = 0;
                        }
                        if (paramBoolean) {
                          //  if (i)
                                return str;
                          //  continue;
                        }
                        if (!paramBoolean) {
                            String str1;
                            i = str.indexOf('%');
                            if (i < 0) {
                                str1 = str.toUpperCase();
                            } else {
                                str1 = str.substring(0, i).toUpperCase();
                            }
                            return str1;
                        }
                    }
                }
            }
        } catch (Exception exception) {}
        return null;

    }

    // CellInfo#isRegistered / getCellSignalStrength — API 17+.
    @SuppressLint("NewApi")
    private void updateRssiByCellInfo(DetailedInfo.Mobile mobile, List<CellInfo> list, int i, int i2) {
        for (CellInfo next : list) {
            if (next.isRegistered()) {
                if (next instanceof CellInfoGsm) {
                    int level = ((CellInfoGsm) next).getCellSignalStrength().getLevel();
                    if (mobile.getRssi() == null || mobile.getRssi().intValue() < level) {
                        mobile.setRssi(Integer.valueOf(level));
                    }
                } else if (next instanceof CellInfoLte) {
                    int level2 = ((CellInfoLte) next).getCellSignalStrength().getLevel();
                    if (mobile.getRssi() == null || mobile.getRssi().intValue() < level2) {
                        mobile.setRssi(Integer.valueOf(level2));
                    }
                } else if (next instanceof CellInfoWcdma) {
                    int level3 = ((CellInfoWcdma) next).getCellSignalStrength().getLevel();
                    if (mobile.getRssi() == null || mobile.getRssi().intValue() < level3) {
                        mobile.setRssi(Integer.valueOf(level3));
                    }
                }
            }
        }
    }

    private String getProtocols(WifiConfiguration wifiConfiguration) {
        String str = "";
        for (int i = 0; i < wifiConfiguration.allowedProtocols.size(); i++) {
            if (wifiConfiguration.allowedProtocols.get(i)) {
                if (str.length() > 0) {
                    str = str + ",";
                }
                str = str + WifiConfiguration.Protocol.strings[i];
            }
        }
        return str;
    }

    private boolean uploadData() {
        List<DetailedInfo> select = InfoHistoryTable.select(DatabaseHelper.instance(this.context).getReadableDatabase(), 10);
        if (select == null || select.size() == 0) {
            return true;
        }
        ServerService serverServiceInstance = ServerServiceKeeper.getServerServiceInstance(this.context);
        ServerService secondaryServerServiceInstance = ServerServiceKeeper.getSecondaryServerServiceInstance(this.context);
        Response<ResponseBody> response = null;
        try {
            response = serverServiceInstance.sendDetailedInfo(this.settingsHelper.getServerProject(), this.settingsHelper.getDeviceId(), select).execute();
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (response == null) {
            try {
                response = secondaryServerServiceInstance.sendDetailedInfo(this.settingsHelper.getServerProject(), this.settingsHelper.getDeviceId(), select).execute();
            } catch (Exception e2) {
                RemoteLogger.log(this.context, Const.LOG_WARN, "DetailedInfo: secondary upload failed: " + e2.getMessage());
                return false;
            }
        }
        // response может остаться null, если оба запроса завершились исключением
        // (разбор null в фоновом потоке WorkManager приводил к NPE).
        if (!ResponseUtils.isSuccessful(response)) {
            return false;
        }
        InfoHistoryTable.delete(DatabaseHelper.instance(this.context).getWritableDatabase(), select);
        return true;
    }
}
