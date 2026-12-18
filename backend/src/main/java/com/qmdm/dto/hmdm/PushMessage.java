package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import org.json.JSONObject;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class PushMessage {
    private String messageType;
    private String payload;

    // Константы типов сообщений (как в оригинале)
    public static final String TYPE_CONFIG_UPDATING = "configUpdating";
    public static final String TYPE_CONFIG_UPDATED = "configUpdated";
    public static final String TYPE_RUN_APP = "runApp";
    public static final String TYPE_BROADCAST = "broadcast";
    public static final String TYPE_UNINSTALL_APP = "uninstallApp";
    public static final String TYPE_DELETE_FILE = "deleteFile";
    public static final String TYPE_PURGE_DIR = "purgeDir";
    public static final String TYPE_DELETE_DIR = "deleteDir";
    public static final String TYPE_PERMISSIVE_MODE = "permissiveMode";
    public static final String TYPE_RUN_COMMAND = "runCommand";
    public static final String TYPE_REBOOT = "reboot";
    public static final String TYPE_EXIT_KIOSK = "exitKiosk";
    public static final String TYPE_CLEAR_DOWNLOADS = "clearDownloadHistory";
    public static final String TYPE_INTENT = "intent";
    public static final String TYPE_GRANT_PERMISSIONS = "grantPermissions";
    public static final String TYPE_ADMIN_PANEL = "adminPanel";
    public static final String TYPE_CLEAR_APP_DATA = "clearAppData";
    // Удалённая поддержка (B3.2). Payload — JSON с {@code artifactId} (и {@code path}
    // для файловых команд): по нему устройство заявляет выгрузку артефакта.
    public static final String TYPE_REQUEST_SCREENSHOT = "requestScreenshot";
    public static final String TYPE_LIST_FILES = "listFiles";
    public static final String TYPE_PULL_FILE = "pullFile";

    /**
     * Сообщение администратора (Этап 1): payload — JSON
     * {@code {commandId, messageId, from, title, text, severity, requireAck, expiresAt}}.
     *
     * <p>Клиент показывает текст пользователю и подтверждает показ
     * ({@code POST /rest/plugins/devicemessages/public/{number}/ack}).
     */
    public static final String TYPE_MESSAGE = "message";

    // Вспомогательный метод для получения payload как JSONObject (опционально)
    public JSONObject getPayloadJSON() {
        if (payload != null) {
            try {
                return new JSONObject(payload);
            } catch (Exception e) {
                // Логирование ошибки, если нужно
            }
        }
        return null;
    }
}
