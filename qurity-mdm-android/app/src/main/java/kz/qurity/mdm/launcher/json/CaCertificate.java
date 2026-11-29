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

package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Публичный CA-сертификат, раздаваемый сервером (G9).
 *
 * <p>Устройство скачивает сертификат, сверяет {@link #sha256} с фактическим содержимым
 * и только затем устанавливает ({@code installCaCert}). Проверка хеша обязательна —
 * иначе повреждённый или подменённый в канале CA был бы установлен как доверенный.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class CaCertificate {

    private String name;
    private String sha256;
    private String pem;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public String getPem() {
        return pem;
    }

    public void setPem(String pem) {
        this.pem = pem;
    }
}
