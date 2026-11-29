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
 * Отчёт о завершении сессии (G10): тело запроса {@code close}.
 *
 * <p><b>Причина обязательна.</b> Без неё сервер не смог бы отличить «администратор
 * остановил» от «связь пропала», а индикатор в панели «висел» бы на несуществующей сессии.
 * Значения ограничены набором — свободный текст сделал бы журнал непригодным для разбора.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class RemoteCloseRequest {

    /** {@code STOP} | {@code TTL} | {@code HEARTBEAT} | {@code ERROR} | {@code USER}. */
    public static final String REASON_STOP = "STOP";
    public static final String REASON_TTL = "TTL";
    public static final String REASON_HEARTBEAT = "HEARTBEAT";
    public static final String REASON_ERROR = "ERROR";
    public static final String REASON_USER = "USER";

    /** Причина закрытия (см. константы). */
    private String reason;

    /** Сколько кадров успело уйти (агрегат; содержимое кадров не передаётся и не хранится). */
    private Long framesSent;

    /** Описание ошибки (без секретов и без текста ввода). */
    private String errorMessage;

    public RemoteCloseRequest() {
    }

    public RemoteCloseRequest(String reason, Long framesSent, String errorMessage) {
        this.reason = reason;
        this.framesSent = framesSent;
        this.errorMessage = errorMessage;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Long getFramesSent() {
        return framesSent;
    }

    public void setFramesSent(Long framesSent) {
        this.framesSent = framesSent;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}
