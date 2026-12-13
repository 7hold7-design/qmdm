package com.qmdm.util;

import java.util.Locale;

/**
 * Нормализация «своего» ярлыка приложения (раздел конфигурации «Приложения и файлы»):
 * названия подписи и картинки-иконки.
 *
 * <p><b>Почему отдельный класс.</b> Оба значения приходят из панели, то есть считаются
 * недоверенным вводом ({@code .clinerules/04-security-mdm.md} §2): название рисуется на экране
 * устройства, а URL картинки загружается клиентом (Glide) — то есть уходит на сеть.
 * Проверки обязаны быть детерминированными и покрытыми тестами, поэтому они вынесены
 * в чистые функции (паттерн {@link SafeFileNamePolicy}, {@code FileAccessPolicy} на клиенте).
 *
 * <p><b>Правила (жёсткие):</b>
 * <ul>
 *   <li>название: удаляются управляющие символы ({@code \p{Cntrl}} — переводы строк, табуляции,
 *       DEL), выполняется {@code trim}, результат обрезается до {@link #MAX_LABEL_LENGTH};
 *       пустая строка → {@code null} («системное название»);</li>
 *   <li>URL картинки: управляющие символы удаляются (частый случай — перенос строки при вставке
 *       ссылки из буфера обмена), затем разрешены <b>только</b> схемы {@code http://} и
 *       {@code https://} (закрывает {@code javascript:}, {@code data:}, {@code content:},
 *       {@code file:}, относительные пути), любые пробельные символы в адресе → отклонение,
 *       длина ≤ {@link #MAX_URL_LENGTH}; всё прочее → {@code null}.</li>
 * </ul>
 *
 * <p>{@code null} на выходе означает «не задано» и НЕ подставляется значением каталога приложений
 * (см. {@code memory-bank/adr-020-app-shortcut-per-config.md}).
 */
public final class AppIconPolicy {

    /** Предел длины названия ярлыка (равно {@code applications.name}/{@code icon_text}). */
    public static final int MAX_LABEL_LENGTH = 255;

    /** Предел длины URL картинки (равно колонке {@code icon_url}). */
    public static final int MAX_URL_LENGTH = 1024;

    private AppIconPolicy() {
    }

    /**
     * Нормализует название ярлыка.
     *
     * @param raw значение из панели (может быть {@code null})
     * @return безопасное название либо {@code null}, если после нормализации ничего не осталось
     */
    public static String normalizeLabel(String raw) {
        if (raw == null) {
            return null;
        }
        String cleaned = raw.replaceAll("\\p{Cntrl}", "").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        if (cleaned.length() > MAX_LABEL_LENGTH) {
            cleaned = cleaned.substring(0, MAX_LABEL_LENGTH).trim();
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    /**
     * Нормализует URL картинки ярлыка.
     *
     * @param raw значение из панели (может быть {@code null})
     * @return URL со схемой {@code http}/{@code https} либо {@code null} (системная иконка)
     */
    public static String normalizeUrl(String raw) {
        if (raw == null) {
            return null;
        }
        String cleaned = raw.replaceAll("\\p{Cntrl}", "").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        if (cleaned.length() > MAX_URL_LENGTH) {
            return null; // не обрезаем: «половина URL» — это заведомо нерабочая ссылка
        }
        if (cleaned.chars().anyMatch(Character::isWhitespace)) {
            return null;
        }
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return null;
        }
        // Схема есть, но должна быть и «остальная» часть адреса: "https://" — не ссылка
        String rest = cleaned.substring(cleaned.indexOf("//") + 2);
        return rest.isEmpty() ? null : cleaned;
    }
}
