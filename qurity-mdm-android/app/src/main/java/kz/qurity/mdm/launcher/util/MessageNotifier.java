package kz.qurity.mdm.launcher.util;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.json.LocalMessage;
import kz.qurity.mdm.launcher.ui.MainActivity;

/**
 * Показ сообщения администратора пользователю: немедленный сигнал в лаунчер + системное уведомление.
 *
 * <p><b>Почему два канала.</b> Лаунчер — это HOME-приложение киоска, поэтому диалог виден почти
 * всегда; но если в этот момент на экране другое разрешённое приложение, сообщение не должно
 * потеряться — его удерживает уведомление. Сигнал идёт локальным broadcast (внутри процесса),
 * а не через систему: он не должен выходить за пределы приложения.
 *
 * <p><b>Текст не логируется</b> ({@code 04-security-mdm.md} §1.2) — в уведомление попадает
 * содержимое сообщения, в лог только идентификатор и длина ({@link MessageDisplayPolicy#describeForLog}).
 */
public final class MessageNotifier {

    public static final String CHANNEL_ID = "qmdm_messages";

    /** Отдельный id: не пересекается с индикатором G10 (114) и уведомлениями сервисов. */
    public static final int NOTIFICATION_ID = 118;

    private MessageNotifier() {
    }

    /** Опубликовать сообщение: сигнал в UI + уведомление. */
    public static void publish(Context context, LocalMessage message) {
        if (context == null || message == null) {
            return;
        }
        broadcastToLauncher(context, message);
        postNotification(context, message);
    }

    /** Немедленный показ: лаунчер и экран блокировки слушают этот локальный broadcast. */
    private static void broadcastToLauncher(Context context, LocalMessage message) {
        try {
            Intent intent = new Intent(Const.ACTION_SHOW_MESSAGE);
            intent.putExtra(Const.EXTRA_MESSAGE_ID, message.getMessageId());
            LocalBroadcastManager.getInstance(context).sendBroadcast(intent);
        } catch (Throwable t) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Admin message broadcast failed: " + t.getMessage());
        }
    }

    /**
     * Системное уведомление (удерживает сообщение, если лаунчер не на экране).
     *
     * <p>Разрешение {@code POST_NOTIFICATIONS} (Android 13+) может быть не выдано — тогда
     * уведомление не показывается, но это не ошибка: диалог в лаунчере всё равно покажет
     * сообщение при следующем возврате на рабочий стол.
     */
    @SuppressLint("MissingPermission")
    private static void postNotification(Context context, LocalMessage message) {
        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                        context.getString(R.string.admin_message_channel_name),
                        NotificationManager.IMPORTANCE_DEFAULT);
                channel.setDescription(context.getString(R.string.admin_message_channel_description));
                manager.createNotificationChannel(channel);
            }
            if (!areNotificationsEnabled(context)) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Admin message notification skipped: notifications disabled");
                return;
            }

            Intent openIntent = new Intent(context, MainActivity.class);
            openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent contentIntent = PendingIntent.getActivity(context, 0, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            String title = message.getTitle() != null && !message.getTitle().trim().isEmpty()
                    ? message.getTitle()
                    : context.getString(R.string.admin_message_title_default);

            Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setContentTitle(title)
                    .setContentText(MessageDisplayPolicy.clip(message.getText(),
                            MessageDisplayPolicy.NOTIFICATION_TEXT_LENGTH))
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(
                            MessageDisplayPolicy.clip(message.getText(),
                                    MessageDisplayPolicy.MAX_TEXT_LENGTH)))
                    .setSmallIcon(R.drawable.ic_qrity_shield)
                    .setAutoCancel(true)
                    .setContentIntent(contentIntent)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build();
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification);
        } catch (Throwable t) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Admin message notification failed: " + t.getMessage());
        }
    }

    private static boolean areNotificationsEnabled(Context context) {
        try {
            return NotificationManagerCompat.from(context).areNotificationsEnabled();
        } catch (Throwable t) {
            return false;
        }
    }
}
