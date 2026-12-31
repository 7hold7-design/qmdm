package com.qmdm.service.lost;

/**
 * Чистая логика режима «Потеряно» (анти-кража).
 *
 * <p><b>Почему отдельный класс.</b> Значения режима (сообщение, контакты) — недоверенный ввод из
 * панели ({@code 04-security-mdm.md} §2). Нормализация, ограничения длины, проверка «есть хотя бы
 * один контакт» и клампинг TTL проверяются JVM-тестами ({@code LostModePolicyTest}) — как
 * {@code FileAccessPolicy}. Ошибка здесь означала бы либо «залипший» режим без контактов, либо
 * утечку управляющих символов в UI устройства.
 *
 * <p>Разбор решений — {@code memory-bank/adr-035-lost-mode.md}.
 */
public final class LostModePolicy {

    public static final int MAX_MESSAGE_LENGTH = 500;
    public static final int MAX_PHONE_LENGTH = 64;
    public static final int MAX_EMAIL_LENGTH = 255;

    /** Границы TTL режима (в часах): 1 час .. 30 суток. Значение вне границ клампится. */
    public static final int MIN_TTL_HOURS = 1;
    public static final int MAX_TTL_HOURS = 720;

    /** Дефолтный TTL, если не задан (7 суток). */
    public static final int DEFAULT_TTL_HOURS = 168;

    private LostModePolicy() {
    }

    /**
     * Нормализует свободный текст: убирает управляющие символы (кроме переводов строки/табуляции),
     * обрезает пробелы и ограничивает длину. Пустое значение → {@code null}.
     */
    public static String sanitizeText(String value, int maxLength) {
        return sanitize(value, maxLength, true);
    }

    /** Контакт (телефон/email): как {@link #sanitizeText}, но переводы строк заменяются пробелом. */
    public static String sanitizeContact(String value, int maxLength) {
        return sanitize(value, maxLength, false);
    }

    private static String sanitize(String value, int maxLength, boolean keepNewlines) {
        if (value == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\n') {
                sb.append(keepNewlines ? '\n' : ' ');
            } else if (c == '\t') {
                sb.append(' ');
            } else if (c < 0x20 || c == 0x7F) {
                // прочие управляющие символы отбрасываем
            } else {
                sb.append(c);
            }
        }
        String trimmed = sb.toString().trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    /**
     * Достаточно ли данных, чтобы включить режим: должен быть указан **хотя бы один** способ
     * возврата (телефон или email). Иначе экран был бы «бесполезной» блокировкой без контактов.
     */
    public static boolean hasContact(String contactPhone, String contactEmail) {
        return notBlank(contactPhone) || notBlank(contactEmail);
    }

    /** Приводит TTL к допустимому диапазону; {@code null}/неположительное — дефолт. */
    public static int clampTtlHours(Integer hours) {
        if (hours == null || hours <= 0) {
            return DEFAULT_TTL_HOURS;
        }
        if (hours < MIN_TTL_HOURS) {
            return MIN_TTL_HOURS;
        }
        if (hours > MAX_TTL_HOURS) {
            return MAX_TTL_HOURS;
        }
        return hours;
    }

    /**
     * Описание режима <b>для лога/аудита</b>: без текста сообщения и без контактов
     * ({@code 04-security-mdm.md} §1.2, §7).
     */
    public static String describeForLog(boolean enabled, String message, String phone, String email) {
        return "lostMode=" + enabled
                + " messageLength=" + (message == null ? 0 : message.length())
                + " hasPhone=" + notBlank(phone)
                + " hasEmail=" + notBlank(email);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
