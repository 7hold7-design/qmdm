package kz.qurity.mdm.launcher.ui;

import android.app.Activity;
import android.app.Dialog;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.db.DatabaseHelper;
import kz.qurity.mdm.launcher.db.MessageTable;
import kz.qurity.mdm.launcher.helper.DialogStyleHelper;
import kz.qurity.mdm.launcher.json.LocalMessage;
import kz.qurity.mdm.launcher.json.MessageAckRequest;
import kz.qurity.mdm.launcher.util.MessageAckSender;
import kz.qurity.mdm.launcher.util.MessageDisplayPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;

/**
 * Показ сообщения администратора в UI (диалог внутри лаунчера или экрана блокировки).
 *
 * <p><b>Почему диалог, а не отдельная Activity.</b> Лаунчер — HOME-приложение киоска: отдельная
 * активность поверх lock task выглядела бы как смена приложения и могла «выбить» режим киоска.
 * Диалог внутри уже видимой активности безопаснее и заметнее.
 *
 * <p><b>Что делает показ.</b> Помечает сообщение показанным, отправляет на сервер {@code DELIVERED}
 * (иначе сервер считал бы сообщение недоставленным и присылал его снова) и показывает текст как
 * обычный текст. Если сервер требует подтверждение, диалог нельзя закрыть фоном или кнопкой
 * «назад», а «Ознакомлен» отправляет {@code READ}.
 *
 * <p>Текст сообщения в лог не пишется — только {@code messageId} и длина
 * ({@link MessageDisplayPolicy#describeForLog}).
 */
public final class MessageDialogHelper {

    /** Сколько сообщений показать подряд за один заход (защита от «ленты» при залежавшейся очереди). */
    private static final int MAX_CONSECUTIVE = 5;

    /**
     * Предел высоты области текста сообщения — доля высоты экрана. Сообщение приходит длиной до
     * 2000 знаков; без ограничения диалог вышел бы за границы экрана (текст остаётся целиком —
     * область становится прокручиваемой).
     */
    private static final float MAX_BODY_HEIGHT_FRACTION = 0.5f;

    /**
     * Ширина окна диалога — доля ширины экрана (85–90 %). Ширину задаём явно и **после**
     * {@code dialog.show()}: {@code setContentView()}/{@code installDecor()} перезаписывают
     * атрибуты окна, поэтому ширина, назначенная до показа, теряется (проверено на RF8N90KMN9J:
     * окно оставалось 553 px ≈ 210 dp, заголовок и текст переносились по 1–2 слова).
     * Доля + потолок {@link #MAX_WIDTH_DP} дают одинаковый вид и на телефоне, и на планшете.
     */
    private static final float DIALOG_WIDTH_FRACTION = 0.9f;

    /** Потолок ширины окна диалога в dp (планшеты/большие экраны), см. {@link #DIALOG_WIDTH_FRACTION}. */
    private static final int MAX_WIDTH_DP = 380;

    /** Сообщения, диалог которых открыт сейчас: повторный broadcast не должен открыть второй. */
    private static final Set<String> VISIBLE = new HashSet<>();

    private MessageDialogHelper() {
    }

    /** Немедленный показ конкретного сообщения (по локальному broadcast от {@code MessageNotifier}). */
    public static void show(Activity activity, String messageId) {
        if (activity == null || messageId == null || !isUsable(activity)) {
            return;
        }
        if (VISIBLE.contains(messageId)) {
            return;
        }
        LocalMessage message = load(activity, messageId);
        if (message == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!MessageDisplayPolicy.shouldShow(message.getExpiresAt(), now,
                message.getShownAt() > 0, message.getReadAt() > 0, message.isRequireAck())) {
            return;
        }
        present(activity, message, 0);
    }

    /** Показывает накопившиеся непоказанные сообщения (старт лаунчера / открытие экрана блокировки). */
    public static void showPending(Activity activity) {
        showNext(activity, MAX_CONSECUTIVE);
    }

    private static void showNext(Activity activity, int remaining) {
        if (remaining <= 0 || !isUsable(activity)) {
            return;
        }
        SQLiteDatabase db = writableDb(activity);
        if (db == null) {
            return;
        }
        List<LocalMessage> pending = MessageTable.selectToShow(db, System.currentTimeMillis(), 1);
        if (pending.isEmpty()) {
            return;
        }
        LocalMessage next = pending.get(0);
        if (VISIBLE.contains(next.getMessageId())) {
            return;
        }
        present(activity, next, remaining - 1);
    }

    /** Показывает диалог и фиксирует факт показа. */
    private static void present(Activity activity, LocalMessage message, int remaining) {
        SQLiteDatabase db = writableDb(activity);
        if (db == null) {
            return;
        }
        MessageTable.markShown(db, message.getMessageId(), System.currentTimeMillis());
        // Подтверждаем показ сразу: диалог уже видит пользователь, а серверу иначе пришлось бы
        // считать сообщение недоставленным и присылать его повторно.
        MessageAckSender.send(activity, message, MessageAckRequest.STATUS_DELIVERED);
        RemoteLogger.log(activity, Const.LOG_INFO,
                "Admin message shown: " + MessageDisplayPolicy.describeForLog(message));

        VISIBLE.add(message.getMessageId());

        final boolean requireAck = message.isRequireAck();
        // Окно сообщения — ЕДИНСТВЕННОЕ, всегда тёмное (не следует теме): выделяется как уведомление.
        // Фон окна задаёт САМА ТЕМА (QmdmMessageDialog -> @drawable/bg_message_dialog), поэтому общий
        // DialogStyleHelper.applyRoundedWindow() здесь вызывать НЕЛЬЗЯ: он ставит тему-зависимый
        // @drawable/bg_dialog, и в светлой теме окно сообщения становилось белым, а светлый текст
        // на нём — нечитаемым (поймано прогоном на устройстве 2026-12-19).
        final Dialog dialog = DialogStyleHelper.createBrandedMessage(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View content = LayoutInflater.from(activity)
                .inflate(R.layout.dialog_admin_message, null, false);
        dialog.setContentView(content);

        TextView title = content.findViewById(R.id.adminMessageTitle);
        if (title != null) {
            title.setText(titleFor(activity, message));
        }
        TextView body = content.findViewById(R.id.adminMessageBody);
        if (body != null) {
            body.setText(bodyFor(activity, message));
        }
        Button action = content.findViewById(R.id.adminMessageButton);
        if (action != null) {
            action.setText(requireAck ? activity.getString(R.string.admin_message_ack)
                    : activity.getString(R.string.admin_message_ok));
            action.setOnClickListener(v -> {
                acknowledge(activity, message);
                dialog.dismiss();
            });
        }

        // Требование подтверждения нельзя обойти кнопкой «назад» или тапом по фону.
        dialog.setCancelable(!requireAck);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(d -> {
            VISIBLE.remove(message.getMessageId());
            if (remaining > 0) {
                showNext(activity, remaining);
            }
        });
        dialog.show();
        applyDialogWidth(activity, dialog);
        capBodyHeight(activity, content.findViewById(R.id.adminMessageScroll));
    }

    /**
     * Ширина окна — 85–90 % экрана с потолком {@link #MAX_WIDTH_DP} dp. Задаётся **после**
     * {@code dialog.show()}: {@code setContentView()}/{@code installDecor()} при показе
     * перезаписывают атрибуты окна, поэтому более ранний {@code setLayout} теряется (проверено
     * на RF8N90KMN9J: окно оставалось 553 px ≈ 210 dp, заголовок и текст переносились по 1–2 слова).
     */
    private static void applyDialogWidth(Activity activity, Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
        int target = Math.min((int) (screenWidth * DIALOG_WIDTH_FRACTION), dp(activity, MAX_WIDTH_DP));
        window.setLayout(target, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    /**
     * Ограничивает высоту области текста половиной высоты экрана: сообщение может быть длинным
     * (до 2000 знаков), и без ограничения диалог вышел бы за границы экрана. Текст при этом
     * остаётся целиком — область становится прокручиваемой.
     */
    private static void capBodyHeight(Activity activity, View body) {
        if (body == null) {
            return;
        }
        body.post(() -> {
            int max = (int) (activity.getResources().getDisplayMetrics().heightPixels
                    * MAX_BODY_HEIGHT_FRACTION);
            if (body.getHeight() > max) {
                ViewGroup.LayoutParams params = body.getLayoutParams();
                params.height = max;
                body.setLayoutParams(params);
            }
        });
    }

    /** dp → px (ширина окна диалога задаётся в dp, а не в пикселях). */
    private static int dp(Activity activity, int valueDp) {
        return (int) (valueDp * activity.getResources().getDisplayMetrics().density);
    }

    /** Пользователь нажал «Ознакомлен»: отметка локально + подтверждение {@code READ} на сервер. */
    private static void acknowledge(Activity activity, LocalMessage message) {
        if (!message.isRequireAck()) {
            return;
        }
        SQLiteDatabase db = writableDb(activity);
        if (db != null) {
            MessageTable.markRead(db, message.getMessageId(), System.currentTimeMillis());
        }
        MessageAckSender.send(activity, message, MessageAckRequest.STATUS_READ);
        RemoteLogger.log(activity, Const.LOG_INFO,
                "Admin message acknowledged: messageId=" + message.getMessageId());
    }

    private static LocalMessage load(Activity activity, String messageId) {
        SQLiteDatabase db = writableDb(activity);
        return db == null ? null : MessageTable.find(db, messageId);
    }

    private static SQLiteDatabase writableDb(Activity activity) {
        try {
            return DatabaseHelper.instance(activity).getWritableDatabase();
        } catch (Exception e) {
            RemoteLogger.log(activity, Const.LOG_WARN,
                    "Admin message storage unavailable: " + e.getMessage());
            return null;
        }
    }

    private static String titleFor(Activity activity, LocalMessage message) {
        if (message.getTitle() != null && !message.getTitle().trim().isEmpty()) {
            return message.getTitle().trim();
        }
        return activity.getString(R.string.admin_message_title_default);
    }

    private static String bodyFor(Activity activity, LocalMessage message) {
        String text = message.getText() == null ? "" : message.getText().trim();
        if (!TextUtils.isEmpty(message.getSender())) {
            return text + "\n\n" + activity.getString(R.string.admin_message_from, message.getSender());
        }
        return text;
    }

    /** Активность ещё жива — диалог показывать можно. */
    private static boolean isUsable(Activity activity) {
        if (activity.isFinishing()) {
            return false;
        }
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1 || !activity.isDestroyed();
    }
}
