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
 * Подтверждение готовности устройства к сессии (G10): тело запроса {@code claim}.
 *
 * <p>Смысл — «foreground-сервис поднят, уведомление-индикатор показано, готов подключаться».
 * Сервер по этому вызову повторно проверяет политику и выдаёт одноразовый токен.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class RemoteClaimRequest {

    /** Версия Android (API level): сервер проверит её повторно. */
    private Integer apiLevel;

    /**
     * Доступна ли инъекция на этом устройстве (есть ли
     * {@code canPerformGestures}). Значение информативное: <b>право</b> на управление
     * определяет роль администратора на сервере, а не устройство.
     */
    private Boolean gesturesAvailable;

    /** Версия протокола кадров, поддерживаемая клиентом. */
    private String protocolVersion;

    /** Стандартный конструктор для Jackson. */
    public RemoteClaimRequest() {
    }

    /** Удобный конструктор для отправки. */
    public RemoteClaimRequest(Integer apiLevel, Boolean gesturesAvailable, String protocolVersion) {
        this.apiLevel = apiLevel;
        this.gesturesAvailable = gesturesAvailable;
        this.protocolVersion = protocolVersion;
    }

    public Integer getApiLevel() {
        return apiLevel;
    }

    public void setApiLevel(Integer apiLevel) {
        this.apiLevel = apiLevel;
    }

    public Boolean getGesturesAvailable() {
        return gesturesAvailable;
    }

    public void setGesturesAvailable(Boolean gesturesAvailable) {
        this.gesturesAvailable = gesturesAvailable;
    }

    public String getProtocolVersion() {
        return protocolVersion;
    }

    public void setProtocolVersion(String protocolVersion) {
        this.protocolVersion = protocolVersion;
    }
}
