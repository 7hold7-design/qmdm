package kz.qurity.mdm.launcher.util;

import android.content.Context;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.LocalMessage;
import kz.qurity.mdm.launcher.json.MessageAckRequest;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;

import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * Подтверждение сообщения администратора на сервере ({@code DELIVERED} / {@code READ}).
 *
 * <p><b>Почему это важно.</b> Публикация в MQTT означает лишь «брокер принял»: сервер не знает,
 * увидел ли сообщение человек. Пока подтверждения нет, команда остаётся {@code PENDING}
 * и сообщение приходит снова — поэтому подтверждение отправляется и при повторном получении.
 *
 * <p>Отправка идёт в оба контура (primary → secondary), как и остальные вызовы клиента, и
 * выполняется в фоне ({@code BackgroundRunner}) — показ сообщения не должен ждать сети.
 * Ошибка не «глотается»: она пишется в {@code RemoteLogger}. Текст сообщения в лог не попадает.
 */
public final class MessageAckSender {

    private MessageAckSender() {
    }

    /** Отправить подтверждение (фоном). Молча выходит, если сервер не дал {@code commandId}. */
    public static void send(Context context, LocalMessage message, String status) {
        if (context == null || message == null || status == null) {
            return;
        }
        final String commandId = message.getCommandId();
        if (commandId == null || commandId.trim().isEmpty()) {
            // Старый сервер не передаёт commandId — подтвердить нечего (сообщение всё равно показано).
            return;
        }
        final Context appContext = context.getApplicationContext();
        final String messageId = message.getMessageId();
        BackgroundRunner.run(() -> sendSync(appContext, commandId, messageId, status));
    }

    private static void sendSync(Context context, String commandId, String messageId, String status) {
        try {
            SettingsHelper settingsHelper = SettingsHelper.getInstance(context);
            String project = settingsHelper.getServerProject();
            String deviceId = settingsHelper.getDeviceId();

            MessageAckRequest request = new MessageAckRequest();
            request.setCommandId(commandId);
            request.setMessageId(messageId);
            request.setStatus(status);

            Response<ResponseBody> response = null;
            try {
                response = ServerServiceKeeper.getServerServiceInstance(context)
                        .ackMessage(project, deviceId, request).execute();
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Message ack failed (primary): " + e.getMessage());
            }
            if (!ResponseUtils.isSuccessful(response)) {
                try {
                    ServerServiceKeeper.getSecondaryServerServiceInstance(context)
                            .ackMessage(project, deviceId, request).execute();
                } catch (Exception e) {
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "Message ack failed (secondary): " + e.getMessage());
                }
            }
            // В логе — только идентификаторы и статус (текста сообщения здесь нет и быть не должно).
            RemoteLogger.log(context, Const.LOG_INFO,
                    "Message ack sent: status=" + status + " commandId=" + commandId);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Message ack failed: " + e.getMessage());
        }
    }
}
