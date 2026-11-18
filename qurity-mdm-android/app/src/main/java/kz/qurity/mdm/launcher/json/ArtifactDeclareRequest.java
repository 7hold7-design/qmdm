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
 * Заявка на выгрузку артефакта (B3): {@code POST /rest/artifacts/declare/{number}}.
 *
 * <p>Ответ на неё — одноразовый токен выгрузки. Содержимое уходит отдельным запросом по
 * этому токену: бинарные данные нельзя подписать HMAC-подписью, которая строится по телу
 * как UTF-8-строке.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ArtifactDeclareRequest {

    /** Снимок экрана. */
    public static final String KIND_SCREENSHOT = "SCREENSHOT";

    /** Файл, выгруженный с устройства. */
    public static final String KIND_PULLED_FILE = "PULLED_FILE";

    private String kind;
    private String originalName;
    private String mime;
    private Long sizeBytes;
    private String sha256;

    /**
     * Идентификатор записи, которую сервер создал при отправке команды (пришёл в push).
     *
     * <p>Обязательно передавать, если сервер его прислал: иначе на каждый запрос
     * появится вторая запись, а исходная навсегда останется в статусе «ожидает устройство».
     */
    private Long artifactId;

    /** Идентификатор команды (если сервер его передал) — для трассировки на сервере. */
    private String commandId;

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public String getOriginalName() {
        return originalName;
    }

    public void setOriginalName(String originalName) {
        this.originalName = originalName;
    }

    public String getMime() {
        return mime;
    }

    public void setMime(String mime) {
        this.mime = mime;
    }

    public Long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(Long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public Long getArtifactId() {
        return artifactId;
    }

    public void setArtifactId(Long artifactId) {
        this.artifactId = artifactId;
    }

    public String getCommandId() {
        return commandId;
    }

    public void setCommandId(String commandId) {
        this.commandId = commandId;
    }
}
