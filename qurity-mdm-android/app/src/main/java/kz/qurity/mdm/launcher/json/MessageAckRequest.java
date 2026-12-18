package kz.qurity.mdm.launcher.json;

/**
 * Тело подтверждения сообщения администратора:
 * {@code POST /rest/plugins/devicemessages/public/{number}/ack}.
 *
 * <p>{@code DELIVERED} отправляется сразу после показа сообщения пользователю, {@code READ} —
 * когда пользователь нажал «Ознакомлен». Сервер по этим подтверждениям меняет статус команды:
 * иначе «отправлено» означало бы «брокер принял», а не «человек увидел».
 */
public class MessageAckRequest {

    public static final String STATUS_DELIVERED = "DELIVERED";
    public static final String STATUS_READ = "READ";

    /** {@code commands.id} — пришёл в payload push-сообщения. */
    private String commandId;

    /** Идентификатор рассылки (для трассировки на сервере). */
    private String messageId;

    /** {@code DELIVERED} | {@code READ}. */
    private String status;

    public String getCommandId() {
        return commandId;
    }

    public void setCommandId(String commandId) {
        this.commandId = commandId;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
