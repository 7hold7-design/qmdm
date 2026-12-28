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

package kz.qurity.mdm.launcher.task;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.ApnBootstrapManager;
import kz.qurity.mdm.launcher.helper.DeviceAuthKeyStore;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.DeviceCreateOptions;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.json.ServerConfigResponse;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.util.BackgroundRunner;
import kz.qurity.mdm.launcher.util.PushNotificationMqttWrapper;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.ResponseUtils;

import retrofit2.Response;

public class GetServerConfigTask extends BackgroundRunner< Void, Integer, Integer > {

    private Context context;
    private SettingsHelper settingsHelper;

    private ServerService serverService;
    private ServerService secondaryServerService;

    private String serverHost;
    private String urlTemplate = "{project}/rest/public/sync/configuration/{number}";
    private String errorText;
    // There are actually three types of errors: network error, HTTP error and application error
    // First two should be treated similarly and reported only in the foreground mode
    // This flag is introduced to distinguish between HTTP and application errors
    private boolean isDeviceNotFound;
    // This is the only application error which requires reporting in the background
    private String notFoundError = "error.notfound.device";

    public GetServerConfigTask( Context context ) {
        this.context = context;
        this.settingsHelper = SettingsHelper.getInstance( context );
    }

    public String getErrorText() {
        return errorText;
    }

    @Override
    protected Integer doInBackground( Void... voids ) {
        DeviceCreateOptions createOptions = null;
        if (settingsHelper.getConfig() == null) {
            // APN из QR развёртывания применяем ДО первой синхронизации: на закрытой точке доступа
            // мобильные данные — единственный путь до сервера, а конфигурация с APN приезжает
            // только по связи (memory-bank/plan-qr-apn.md §1). После получения конфигурации
            // владельцем записей становится она сама (ApnPolicyManager.apply).
            ApnBootstrapManager.apply(context);
            // This is a first start, we need to set up additional options to create a device on demand
            createOptions = new DeviceCreateOptions();
            createOptions.setCustomer(settingsHelper.getCreateOptionCustomer());
            createOptions.setConfiguration(settingsHelper.getCreateOptionConfigName());
            createOptions.setGroups(settingsHelper.getCreateOptionGroup());
            if (createOptions.getCustomer() == null &&
                createOptions.getConfiguration() == null &&
                createOptions.getGroups() == null) {
                // No additional options
                createOptions = null;
            }
        }

        try {
            serverService = ServerServiceKeeper.getServerServiceInstance(context);
            secondaryServerService = ServerServiceKeeper.getSecondaryServerServiceInstance(context);
        } catch (Exception e) {
            errorText = "Exception: " + e.getMessage();
            return Const.TASK_NETWORK_ERROR;
        }

        String deviceId = settingsHelper.getDeviceId();
        // Подпись X-Request-Signature не формируется: сервер её не проверяет (ADR-031 §2 п.8).
        // Собственно подпись контура /rest/** — per-device ключ (SignatureInterceptor, ADR-030)
        // и работает поверх OkHttp независимо от этого пути.

        isDeviceNotFound = false;
        try {
            ServerConfig serverConfig = null;
            if (createOptions == null) {
                serverConfig = getServerConfigPlain(deviceId);
            } else {
                serverConfig = createAndGetServerConfigPlain(deviceId, createOptions);
            }

            if (serverConfig != null) {
                if (serverConfig.getNewNumber() != null) {
                    RemoteLogger.log(context, Const.LOG_INFO, "Device number changed from " + settingsHelper.getDeviceId() + " to " + serverConfig.getNewNumber());
                    settingsHelper.setDeviceId(serverConfig.getNewNumber());
                    serverConfig.setNewNumber(null);
                    try {
                        PushNotificationMqttWrapper.getInstance().disconnect(context);
                    } catch (Exception e) {
                    }
                }

                settingsHelper.updateConfig(serverConfig);

                // Device already created, erase the device creation options
                settingsHelper.setDeviceIdUse(null);
                settingsHelper.setCreateOptionCustomer(null);
                settingsHelper.setCreateOptionConfigName(null);
                settingsHelper.setCreateOptionGroup(null);

                // Prevent from occasional launch in the kiosk mode without any possibility to exit!
                if (ProUtils.kioskModeRequired(context) &&
                        !settingsHelper.getConfig().getMainApp().equals(context.getPackageName()) &&
                        !Settings.canDrawOverlays(context) && !BuildConfig.ENABLE_KIOSK_WITHOUT_OVERLAYS) {
                        RemoteLogger.log(context, Const.LOG_WARN, "Kiosk mode disabled: no permission to draw over other windows.");
                        settingsHelper.getConfig().setKioskMode(false);
                        settingsHelper.updateConfig(settingsHelper.getConfig());
                }

                ProUtils.processConfig(context, serverConfig);

                return Const.TASK_SUCCESS;
            } else {
                return isDeviceNotFound ? Const.TASK_ERROR : Const.TASK_NETWORK_ERROR;
            }
        } catch ( Exception e ) {
            e.printStackTrace();
            buildNetworkErrorText(e.getMessage());
        }

        return Const.TASK_NETWORK_ERROR;
    }

    private ServerConfig getServerConfigPlain(String deviceId) throws Exception {
        Response<ServerConfigResponse> response = null;
        try {
            serverHost = settingsHelper.getBaseUrl();
            response = serverService.getServerConfig(settingsHelper.getServerProject(),
                    deviceId, Build.CPU_ABI).execute();
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (response == null) {
            serverHost = settingsHelper.getSecondaryBaseUrl();
            response = secondaryServerService.getServerConfig(settingsHelper.getServerProject(),
                    deviceId, Build.CPU_ABI).execute();
        }

        ServerConfigResponse body = ResponseUtils.body(response);
        if (body != null
                && Const.STATUS_OK.equals(body.getStatus())
                && body.getData() != null) {
            SettingsHelper.getInstance(context).setExternalIp(response.headers().get(Const.HEADER_IP_ADDRESS));
            applyAuthKey(body);
            return body.getData();
        } else {
            // response может быть null (оба сервера упали), а body() — null (204/пустое тело)
            isDeviceNotFound = body != null && notFoundError.equals(body.getMessage());
            buildTaskErrorText(response);
        }
        return null;
    }

    // Apply extra device creation options (need to be used only at first start when config=null!)
    private ServerConfig createAndGetServerConfigPlain(String deviceId, DeviceCreateOptions createOptions) throws Exception {
        Response<ServerConfigResponse> response = null;
        try {
            serverHost = settingsHelper.getBaseUrl();
            response = serverService.createAndGetServerConfig(settingsHelper.getServerProject(),
                    deviceId, Build.CPU_ABI, createOptions).execute();
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (response == null) {
            serverHost = settingsHelper.getSecondaryBaseUrl();
            response = secondaryServerService.createAndGetServerConfig(settingsHelper.getServerProject(),
                    deviceId, Build.CPU_ABI, createOptions).execute();
        }

        ServerConfigResponse body = ResponseUtils.body(response);
        if (body != null
                && Const.STATUS_OK.equals(body.getStatus())
                && body.getData() != null) {
            SettingsHelper.getInstance(context).setExternalIp(response.headers().get(Const.HEADER_IP_ADDRESS));
            applyAuthKey(body);
            return body.getData();
        } else {
            isDeviceNotFound = body != null && notFoundError.equals(body.getMessage());
            buildTaskErrorText(response);
        }
        return null;
    }

    /**
     * Применяет per-device ключ подписи (ADR-030), если сервер его выдал.
     *
     * <p>Ключ приходит только при выдаче/ротации (поле {@code authKey}); в этом случае он
     * импортируется в Android Keystore и используется для подписи {@code /rest/**}. Значение
     * ключа никогда не логируется (§1.2 {@code 04-security-mdm.md}).
     */
    private void applyAuthKey(ServerConfigResponse response) {
        if (response == null) {
            return;
        }
        String key = response.getAuthKey();
        if (key != null && !key.trim().isEmpty()) {
            if (DeviceAuthKeyStore.importKey(key)) {
                RemoteLogger.log(context, Const.LOG_INFO, "Device auth key provisioned");
            } else {
                RemoteLogger.log(context, Const.LOG_WARN, "Failed to provision device auth key");
            }
        }
    }


    private void buildTaskErrorText(Response<ServerConfigResponse> response) {
        String message = "HTTP status: " + ResponseUtils.code(response);
        ServerConfigResponse body = ResponseUtils.body(response);
        if (body != null) {
            message += "\n" +
                    "JSON status: " + body.getStatus() + "\n" +
                    "JSON message: " + body.getMessage();
        }
        buildNetworkErrorText(message);
    }

    private void buildNetworkErrorText(String message) {
        String url = serverHost + urlTemplate
                .replace("{project}", settingsHelper.getServerProject())
                .replace("{number}", settingsHelper.getDeviceId());

        errorText = url + "\n\n" +
                message;

        String tag = queryTag(message);
        if (tag != null) {
            errorText += "\n\nError tag: " +
                    tag;
        }
    }

    private String queryTag(String message) {
        if (message.contains("Trust anchor")) {
            return "trust_anchor";
        }
        return null;
    }
}
