package kz.qurity.mdm.launcher.util;

import kz.qurity.mdm.launcher.json.LocalMessage;

/**
 * Чистая логика показа сообщений администратора.
 *
 * <p><b>Почему отдельный класс.</b> Правила «показывать или нет» и «нормализация важности»
 * проверяются JVM-тестами ({@code MessageDisplayPolicyTest}), как {@code FileAccessPolicy}:
 * на устройстве это видно только глазами, а ошибиться здесь значит либо не показать важное
 * сообщение, либо показывать его бесконечно.
 *
 * <p><b>Текст не логируется</b> ({@code 04-security-mdm.md} §1.2): в логе — только
 * идентификатор рассылки и длина текста ({@link #describeForLog}).
 */
public final class MessageDisplayPolicy {

    /** Ограничение длины текста (совпадает с серверным {@code MessageTargetPolicy.MAX_TEXT_LENGTH}). */
    public static final int MAX_TEXT_LENGTH = 2000;

    public static final int MAX_TITLE_LENGTH = 120;

    /** Сколько знаков текста помещается в системное уведомление (там одна строка). */
    public static final int NOTIFICATION_TEXT_LENGTH = 200;

    private MessageDisplayPolicy() {
    }

    /** Истёк ли срок; {@code 0} (и отрицательное) означают «срок не задан». */
    public static boolean isExpired(long expiresAt, long now) {
        return expiresAt > 0 && now > expiresAt;
    }

    /**
     * Нужно ли показать сообщение пользователю сейчас.
     *
     * <p>Показываем, если срок не истёк и сообщение ещё не показывали. Если требуется
     * подтверждение («Ознакомлен»), а пользователь его не дал, сообщение напоминается при
     * следующем запуске — иначе требование подтверждения ничего не значило бы.
     * Подтверждённое сообщение не показывается повторно никогда.
     */
    public static boolean shouldShow(long expiresAt, long now, boolean shown, boolean read,
                                     boolean requireAck) {
        if (isExpired(expiresAt, now)) {
            return false;
        }
        if (!shown) {
            return true;
        }
        return requireAck && !read;
    }

    /** Приводит важность к известному набору: неизвестное значение → {@code INFO}. */
    public static String normalizeSeverity(String severity) {
        if (severity == null) {
            return "INFO";
        }
        String normalized = severity.trim().toUpperCase(java.util.Locale.ROOT);
        if ("WARNING".equals(normalized) || "CRITICAL".equals(normalized)) {
            return normalized;
        }
        return "INFO";
    }

    /** Обрезка строки по длине (для уведомления и UI; текст не «улучшается», только укорачивается). */
    public static String clip(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength) + "…";
    }

    /**
     * Описание сообщения <b>для лога</b>: только идентификатор и длина текста.
     * Сам текст не выводится никогда ({@code 04-security-mdm.md} §1.2).
     */
    public static String describeForLog(LocalMessage message) {
        if (message == null) {
            return "message=null";
        }
        int length = message.getText() == null ? 0 : message.getText().length();
        return "messageId=" + message.getMessageId() + " severity="
                + normalizeSeverity(message.getSeverity()) + " textLength=" + length
                + " requireAck=" + message.isRequireAck();
    }
}
