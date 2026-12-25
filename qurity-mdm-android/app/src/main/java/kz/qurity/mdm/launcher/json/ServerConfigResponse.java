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

package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties( ignoreUnknown = true )
public class ServerConfigResponse extends ServerResponse {
    private ServerConfig data;

    /**
     * Per-device ключ подписи {@code /rest/**} (ADR-030). Возвращается только при выдаче/ротации
     * (иначе {@code null}). Импортируется в Android Keystore и больше не персистится.
     */
    private String authKey;

    public ServerConfig getData() {
        return data;
    }

    public void setData( ServerConfig data ) {
        this.data = data;
    }

    public String getAuthKey() {
        return authKey;
    }

    public void setAuthKey( String authKey ) {
        this.authKey = authKey;
    }
}
