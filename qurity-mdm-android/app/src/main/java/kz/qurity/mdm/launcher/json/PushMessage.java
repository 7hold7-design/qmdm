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

import org.json.JSONObject;

@JsonIgnoreProperties( ignoreUnknown = true )
public class PushMessage {
    private String messageType;
    private String payload;

    public static final String TYPE_CONFIG_UPDATING = "configUpdating";
    public static final String TYPE_CONFIG_UPDATED = "configUpdated";
    public static final String TYPE_RUN_APP = "runApp";
    public static final String TYPE_UNINSTALL_APP = "uninstallApp";
    public static final String TYPE_DELETE_FILE = "deleteFile";
    public static final String TYPE_PURGE_DIR = "purgeDir";
    public static final String TYPE_DELETE_DIR = "deleteDir";
    public static final String TYPE_PERMISSIVE_MODE = "permissiveMode";
    public static final String TYPE_RUN_COMMAND = "runCommand";
    public static final String TYPE_REBOOT = "reboot";
    /** Сброс пароля/PIN экрана блокировки через reset-token (работает в Direct Boot). */
    public static final String TYPE_PASSWORD_RESET = "passwordReset";
    /** Полный сброс к заводским настройкам — {@code DevicePolicyManager.wipeData(0)}. */
    public static final String TYPE_WIPE_DATA = "wipeData";

    /** Снимок экрана устройства (B3): ответ уходит артефактом, а не push-ом. */
    public static final String TYPE_REQUEST_SCREENSHOT = "requestScreenshot";

    /** Перечисление каталога устройства (B3): ответ идёт снимком каталога. */
    public static final String TYPE_LIST_FILES = "listFiles";

    /** Выгрузка файла с устройства (B3): ответ уходит артефактом. */
    public static final String TYPE_PULL_FILE = "pullFile";

    /** Сканирование установленных приложений (V41): ответ идёт снимком списка приложений. */
    public static final String TYPE_SCAN_APPS = "scanApps";

    /**
     * Сообщение администратора (Этап 1): payload — JSON
     * {@code {commandId, messageId, from, title, text, severity, requireAck, expiresAt}}.
     * Показывается пользователю диалогом; показ подтверждается на сервере.
     */
    public static final String TYPE_MESSAGE = "message";

    // ==================== Удалённое управление (G10) ====================
    //
    // Отличие от B3 (выше) принципиальное: там «команда → один результат», здесь —
    // живая сессия. Устройство поднимает FOREGROUND-сервис с ВИДИМЫМ уведомлением
    // (пользователь обязан видеть, что его экран смотрят), работает и закрывается
    // по команде остановки, по истечении срока или при потере связи.
    // Разбор решений — memory-bank/adr-004-remote-control-transport.md.

    /** Начать сессию удалённого управления: поднять сервис и подключиться к потоку. */
    public static final String TYPE_START_REMOTE_CONTROL = "startRemoteControl";

    /** Остановить сессию: снять уведомление-индикатор и закрыть соединение. */
    public static final String TYPE_STOP_REMOTE_CONTROL = "stopRemoteControl";

    /**
     * Киоск: включить COSU-режим (действие геозоны {@code ENABLE_KIOSK}).
     *
     * <p>Команда лишь <b>переключает</b> киоск: сам режим (основное приложение, набор
     * разрешённых возможностей) по-прежнему описывает конфигурация. Конфигурация не меняется —
     * состояние действует до противоположного действия или команды администратора.
     */
    public static final String TYPE_ENABLE_KIOSK = "enableKiosk";

    /** Киоск: выйти из COSU-режима (действие геозоны {@code DISABLE_KIOSK}). */
    public static final String TYPE_DISABLE_KIOSK = "disableKiosk";

    // ==================== Режим «Потеряно» (анти-кража, V66) ====================
    //
    // lostModeChanged — режим включён/выключен: устройство перечитывает конфигурацию (в ней уже
    // актуальный lostMode) — как configUpdated. playSiren/stopSiren — сирена для поиска устройства.
    // Разбор решений — memory-bank/adr-035-lost-mode.md.

    /** Режим «Потеряно» включён/выключен — перечитать конфигурацию немедленно. */
    public static final String TYPE_LOST_MODE_CHANGED = "lostModeChanged";

    /** Воспроизвести сирену (payload: {@code {"durationSec": <int>}}). */
    public static final String TYPE_PLAY_SIREN = "playSiren";

    /** Остановить сирену. */
    public static final String TYPE_STOP_SIREN = "stopSiren";


    public String getMessageType() {
        return messageType;
    }

    public void setMessageType( String messageType ) {
        this.messageType = messageType;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    public JSONObject getPayloadJSON() {
        if (payload != null) {
            try {
                return new JSONObject(payload);
            } catch (Exception e) {
                // Bad payload
            }
        }
        return null;
    }
}
