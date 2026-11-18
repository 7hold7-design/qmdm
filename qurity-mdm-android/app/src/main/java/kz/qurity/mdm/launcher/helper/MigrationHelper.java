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

package kz.qurity.mdm.launcher.helper;

import android.content.Context;
import android.os.Build;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.ServerConfigResponse;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.server.ServerUrl;
import kz.qurity.mdm.launcher.util.BackgroundRunner;
import kz.qurity.mdm.launcher.util.ResponseUtils;

import java.net.MalformedURLException;

import retrofit2.Response;

public class MigrationHelper {

    public interface CompletionHandler {
        public void onSuccess();
        public void onError(String cause);
    }

    private ServerUrl serverUrl;

    public MigrationHelper(String url) throws MalformedURLException {
        serverUrl = new ServerUrl(url);
    }

    public String getBaseUrl() {
        return serverUrl.baseUrl;
    }

    public String getServerProject() {
        return serverUrl.serverProject;
    }

    public boolean needMigrating(Context context) {
        return !serverUrl.baseUrl.equalsIgnoreCase(SettingsHelper.getInstance(context).getBaseUrl()) ||
               !serverUrl.serverProject.equalsIgnoreCase(SettingsHelper.getInstance(context).getServerProject());
    }

    // Before migration, test that URL is working well
    public void tryNewServer(final Context context, final CompletionHandler completionHandler) {
        new BackgroundRunner<Void, Void, String>() {
            @Override
            protected String doInBackground(Void... voids) {
                final ServerService newServer;
                try {
                    newServer = ServerServiceKeeper.createServerService(serverUrl.baseUrl);
                } catch (Exception e) {
                    return e.getMessage();
                }

                Response<ServerConfigResponse> response = null;
                SettingsHelper settingsHelper = SettingsHelper.getInstance(context);

                String deviceId = settingsHelper.getDeviceId();
                String signature = "";
                try {
                    signature = CryptoHelper.getSHA1String(BuildConfig.REQUEST_SIGNATURE + deviceId);
                } catch (Exception e) {
                }

                try {
                    response = newServer.getServerConfig(serverUrl.serverProject, deviceId, signature, Build.CPU_ABI).execute();
                } catch (Exception e) {
                    e.printStackTrace();
                }

                if (response == null) {
                    return "Network error";
                }

                if (!ResponseUtils.isSuccessful(response)) {
                    return "Bad server response: " + response.message();
                }

                ServerConfigResponse body = ResponseUtils.body(response);
                if (body == null) {
                    return "Empty server response";
                }

                if (!Const.STATUS_OK.equals(body.getStatus())) {
                    return "Bad server status: " + body.getStatus();
                }

                if (body.getData() == null) {
                    return "Failed to parse server response";
                }

                // We get something JSON-like, let's conclude the request has been successful!
                return null;
            }

            @Override
            protected void onPostExecute(String error) {
                if (error == null) {
                    completionHandler.onSuccess();
                } else {
                    completionHandler.onError(error);
                }
            }
        }.execute();
    }
}
