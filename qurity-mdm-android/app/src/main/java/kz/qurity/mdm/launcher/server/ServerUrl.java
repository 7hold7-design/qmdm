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

package kz.qurity.mdm.launcher.server;

import java.net.MalformedURLException;
import java.net.URL;

public class ServerUrl {
    public String baseUrl;
    public String serverProject;

    public ServerUrl(String serverUrl) throws MalformedURLException {
        URL url;
         url = new URL(serverUrl);

        baseUrl = url.getProtocol() + "://" + url.getHost();
        if (url.getPort() != -1) {
            baseUrl += ":" + url.getPort();
        }
        serverProject = url.getPath();
        if (serverProject.endsWith("/")) {
            serverProject = serverProject.substring(0, serverProject.length() - 1);
        }
        if (serverProject.startsWith("/")) {
            serverProject = serverProject.substring(1);
        }
    }
}
