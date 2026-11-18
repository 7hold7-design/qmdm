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

package kz.qurity.mdm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;

import java.net.MalformedURLException;
import java.net.URL;

/**
 * Higher level Qurity MDM integration API incapsulating reconnection to the service and configuration update
 */
public class QurityMDM {

    public interface EventHandler {
        // This method is called when Qurity MDM is ready to answer
        // Get your app settings in this method using MDMService.Preferences.get()
        void onQurityMDMConnected();
        // This is just an informative method which doesn't need any actions
        // It should be followed by Connected() method shortly
        void onQurityMDMDisconnected();
        // Notification about the configuration change
        // Refresh your app settings in this method using MDMService.Preferences.get()
        void onQurityMDMConfigChanged();
    }

    private static QurityMDM instance;

    public static QurityMDM getInstance() {
        if (instance == null) {
            instance = new QurityMDM();
        }
        return instance;
    }

    private MDMService mdmService;
    private boolean mdmConnected = false;
    private boolean mustRun = false;

    private EventHandler eventHandler;
    private Context context;

    private String serverHost;
    private String secondaryServerHost;
    private String serverPath;
    private String deviceId;
    private String custom1;
    private String custom2;
    private String custom3;
    private boolean isManaged;
    private boolean isKiosk;
    private String imei;
    private String serial;
    private int version;
    private String apiKey;

    private BroadcastReceiver configUpdateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Ресивер «неубиваемый»: библиотека не должна ронять приложение-хост
            // из-за исключения при разборе широковещательного интента.
            try {
                String action = intent != null ? intent.getAction() : null;
                if (Const.NOTIFICATION_CONFIG_UPDATED.equals(action) && eventHandler != null) {
                    eventHandler.onQurityMDMConfigChanged();
                }
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }
    };

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    /**
     * Connect to Qurity MDM service
     * @param context
     * @param eventHandler
     * @return true if Qurity MDM exists, false otherwise
     */
    public boolean connect(final Context context, final EventHandler eventHandler) {
        mdmService = MDMService.getInstance();
        this.eventHandler = eventHandler;
        this.context = context;

        boolean wasConnected = mdmConnected;
        if (!mdmService.connect(context, resultHandler)) {
            mdmConnected = false;
            return false;
        }

        if (!wasConnected) {
            // We register the receiver only once
            // so connect() method can be called multiple times
            context.registerReceiver(configUpdateReceiver, new IntentFilter(Const.NOTIFICATION_CONFIG_UPDATED));
        }

        mustRun = true;
        return true;
    }

    public boolean isConnected() {
        return mdmConnected;
    }

    public void disconnect(Context context) {
        mustRun = false;
        mdmConnected = false;
        try {
            context.unregisterReceiver(configUpdateReceiver);
        } catch (Exception e) {
            // Ignore exception if receiver was not registered
        }
    }

    public String getServerHost() {
        try {
            URL url = new URL(serverHost);
            return url.getHost();
        } catch (MalformedURLException e) {
            return null;
        }
    }

    public String getSecondaryServerHost() {
        try {
            URL url = new URL(secondaryServerHost);
            return url.getHost();
        } catch (MalformedURLException e) {
            return null;
        }
    }

    public String getServerPath() {
        return serverPath;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public String getServerUrl() {
        if (serverPath != null && !serverPath.equals("")) {
            return serverHost + "/" + serverPath;
        } else {
            return serverHost;
        }
    }

    public String getSecondaryServerUrl() {
        if (!serverPath.equals("")) {
            return serverHost + "/" + serverPath;
        } else {
            return serverHost;
        }
    }

    public String getCustom(int number) {
        switch (number) {
            case 1:
                return custom1;
            case 2:
                return custom2;
            case 3:
                return custom3;
            default:
                return null;
        }
    }

    public boolean isManaged() {
        return isManaged;
    }

    public boolean isKiosk() {
        return isKiosk;
    }

    public String getSerial() {
        return serial;
    }

    public String getImei() {
        return imei;
    }

    public int getVersion() {
        return version;
    }

    public boolean setCustom(int number, String value) {
        if (!mdmConnected) {
            return false;
        }
        try {
            mdmService.setCustom(number, value);
        } catch (MDMException e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

    /* Automatic reconnection mechanism */

    public MDMService.ResultHandler resultHandler = new MDMService.ResultHandler() {
        @Override
        public void onMDMConnected() {
            mdmConnected = true;

            Bundle data = null;
            boolean authRequired = false;
            try {
                version = mdmService.getVersion();
                if (version > MDMService.INITIAL_VERSION && apiKey != null) {
                    data = mdmService.queryConfig(apiKey);
                } else {
                    // Без ключа конфигурацию отдаёт только процессу самого лаунчера
                    // (техдолг №33). Стороннему приложению launcher вернёт null —
                    // это не сбой, а требование вызвать setApiKey().
                    data = mdmService.queryConfig();
                    authRequired = (data == null);
                }

                if (data == null) {
                    if (authRequired) {
                        android.util.Log.w(Const.LOG_TAG, "Qurity MDM configuration requires an API key. "
                                + "Call QurityMDM.setApiKey(\"<key>\") before connect(): unauthenticated "
                                + "queryConfig() is available to the launcher process only.");
                    }
                } else {
                    serverHost = data.getString(MDMService.KEY_SERVER_HOST);
                    secondaryServerHost = data.getString(MDMService.KEY_SECONDARY_SERVER_HOST);
                    serverPath = data.getString(MDMService.KEY_SERVER_PATH);
                    deviceId = data.getString(MDMService.KEY_DEVICE_ID);
                    custom1 = data.getString(MDMService.KEY_CUSTOM_1);
                    custom2 = data.getString(MDMService.KEY_CUSTOM_2);
                    custom3 = data.getString(MDMService.KEY_CUSTOM_3);
                    // null / false values for older launcher API versions or wrong API key
                    isManaged = data.getBoolean(MDMService.KEY_IS_MANAGED);
                    isKiosk = data.getBoolean(MDMService.KEY_IS_KIOSK);
                    imei = data.getString(MDMService.KEY_IMEI);
                    serial = data.getString(MDMService.KEY_SERIAL);
                }
            } catch (MDMException e) {
                e.printStackTrace();
            }

            if (eventHandler != null) {
                eventHandler.onQurityMDMConnected();
            }
        }

        @Override
        public void onMDMDisconnected() {
            // This may be raised when Qurity MDM launcher is updated or due to a launcher crash
            mdmConnected = false;
            if (mustRun) {
                if (eventHandler != null) {
                    eventHandler.onQurityMDMDisconnected();
                }
                new Handler().postDelayed(new MDMReconnectRunnable(), Const.QMDM_RECONNECT_DELAY_FIRST);
            }
        }
    };

    public class MDMReconnectRunnable implements Runnable {
        @Override
        public void run() {
            if (!mustRun) {
                return;
            }
            if (!mdmService.connect(context, resultHandler)) {
                // Retry in 1 minute
                new Handler().postDelayed(this, Const.QMDM_RECONNECT_DELAY_NEXT);
            }
        }
    }

}
