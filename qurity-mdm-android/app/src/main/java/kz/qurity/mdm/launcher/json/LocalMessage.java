package kz.qurity.mdm.launcher.json;

import org.json.JSONObject;

/**
 * Сообщение администратора (Этап 1): транспортный payload + локальное состояние показа.
 *
 * <p><b>Что приходит от сервера.</b> Push-сообщение типа {@code message} несёт JSON:
 * {@code {commandId, messageId, from, title, text, severity, requireAck, expiresAt}}.
 * {@code messageId} — идентификатор рассылки (один на все устройства): по нему отсекается
 * повторный показ, когда сообщение приходит и по MQTT, и опросом. {@code commandId} нужен,
 * чтобы подтвердить показ именно этой команды.
 *
 * <p><b>Текст — данные администратора, а не доверенный код.</b> Показывается как обычный текст
 * (разметка не поддерживается), в логи не попадает: {@code 04-security-mdm.md} §1.2.
 *
 * <p>Хранится в локальной очереди ({@code db/MessageTable}) — сообщение должно пережить
 * перезапуск приложения и перезагрузку устройства ({@code .clinerules/01-android-client.md} §1.2).
 */
public class LocalMessage {

    /** Идентификатор рассылки (первичный ключ локальной очереди). */
    private String messageId;

    /** {@code commands.id} на сервере — по нему отправляется подтверждение. */
    private String commandId;

    /** Логин администратора-отправителя. */
    private String sender;

    private String title;

    private String text;

    /** {@code INFO} | {@code WARNING} | {@code CRITICAL}. */
    private String severity = "INFO";

    /** Требуется ли подтверждение «Ознакомлен». */
    private boolean requireAck;

    /** Срок актуальности (epoch millis, 0 — без срока): после него не показывать. */
    private long expiresAt;

    /** Время получения сообщения (локальные часы устройства). */
    private long createdAt;

    /** Когда показано пользователю (0 — ещё не показывалось). */
    private long shownAt;

    /** Когда пользователь подтвердил («Ознакомлен»); 0 — не подтверждал. */
    private long readAt;

    /**
     * Разбирает payload push-сообщения.
     *
     * @return сообщение либо {@code null}, если обязательных полей нет (тогда показывать нечего)
     */
    public static LocalMessage fromPayload(JSONObject payload) {
        if (payload == null) {
            return null;
        }
        String messageId = payload.optString("messageId", null);
        String text = payload.optString("text", null);
        if (messageId == null || messageId.trim().isEmpty() || text == null || text.trim().isEmpty()) {
            return null;
        }
        LocalMessage message = new LocalMessage();
        message.messageId = messageId.trim();
        message.commandId = payload.optString("commandId", null);
        message.sender = payload.optString("from", null);
        message.title = payload.optString("title", null);
        message.text = text;
        message.severity = payload.optString("severity", "INFO");
        message.requireAck = payload.optBoolean("requireAck", false);
        message.expiresAt = payload.optLong("expiresAt", 0L);
        message.createdAt = System.currentTimeMillis();
        return message;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getCommandId() {
        return commandId;
    }

    public void setCommandId(String commandId) {
        this.commandId = commandId;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public boolean isRequireAck() {
        return requireAck;
    }

    public void setRequireAck(boolean requireAck) {
        this.requireAck = requireAck;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(long expiresAt) {
        this.expiresAt = expiresAt;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getShownAt() {
        return shownAt;
    }

    public void setShownAt(long shownAt) {
        this.shownAt = shownAt;
    }

    public long getReadAt() {
        return readAt;
    }

    public void setReadAt(long readAt) {
        this.readAt = readAt;
    }
}
