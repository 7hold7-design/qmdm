package com.qmdm.service.message;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Чистая логика рассылки сообщений: отбор получателей, клампы срока, нормализация полей.
 *
 * <p><b>Почему отдельный класс без Spring.</b> Это правила, которые нельзя проверять «на глаз»
 * на боевом парке (рассылка необратима по факту: сообщение уже у людей), поэтому отбор покрыт
 * JVM-тестами ({@code MessageTargetPolicyTest}) — как {@code FileAccessPolicy} и
 * {@code RestrictionPolicy}. Ввод-вывод (БД, MQTT) живёт в {@link MessageService}.
 */
public final class MessageTargetPolicy {

    /** Потолок одной рассылки: массовая операция не должна становиться неуправляемой. */
    public static final int MAX_RECIPIENTS = 20_000;

    /** Сколько номеров показывать в предпросмотре («видно, кому уйдёт»). */
    public static final int SAMPLE_SIZE = 20;

    /** Срок актуальности по умолчанию: сутки — доедет и онлайн (MQTT), и на следующем опросе. */
    public static final int DEFAULT_TTL_MINUTES = 24 * 60;

    public static final int MIN_TTL_MINUTES = 5;

    /** Потолок срока: неделя. Дольше — сообщение «живёт» дольше, чем актуально. */
    public static final int MAX_TTL_MINUTES = 7 * 24 * 60;

    public static final int MAX_TEXT_LENGTH = 2000;

    public static final int MAX_TITLE_LENGTH = 120;

    /**
     * Статусы, при которых устройство не получает рассылку «всему парку».
     * {@code PENDING} (ещё не подключалось) и {@code ACTIVE} — получают.
     */
    private static final Set<String> INACTIVE_STATUSES = Set.of("SUSPENDED", "RETIRED");

    private static final Set<String> SEVERITIES = Set.of("INFO", "WARNING", "CRITICAL");

    private MessageTargetPolicy() {
    }

    /** Устройство в минимальном виде: для отбора достаточно номера и статуса. */
    public record Candidate(String deviceId, String status) {
    }

    /** Отобранные получатели: номера устройств + признак «список обрезан потолком». */
    public record Selection(List<String> deviceIds, boolean truncated) {
    }

    /**
     * Отбирает получателей: убирает пустые номера и дубли, при
     * {@code includeInactive=false} — приостановленные и выведенные устройства, обрезает список
     * по {@link #MAX_RECIPIENTS}. Порядок сохраняется (стабильность важна для предпросмотра).
     */
    public static Selection select(List<Candidate> candidates, boolean includeInactive) {
        LinkedHashSet<String> deviceIds = new LinkedHashSet<>();
        boolean truncated = false;
        if (candidates != null) {
            for (Candidate candidate : candidates) {
                if (candidate == null || candidate.deviceId() == null || candidate.deviceId().isBlank()) {
                    continue;
                }
                String status = candidate.status() == null
                        ? "" : candidate.status().trim().toUpperCase(Locale.ROOT);
                if (!includeInactive && INACTIVE_STATUSES.contains(status)) {
                    // Сообщение некому показывать: устройство выведено или приостановлено.
                    continue;
                }
                if (deviceIds.size() >= MAX_RECIPIENTS) {
                    truncated = true;
                    break;
                }
                deviceIds.add(candidate.deviceId().trim());
            }
        }
        return new Selection(List.copyOf(deviceIds), truncated);
    }

    /** Приводит срок к допустимому диапазону; {@code null} → {@link #DEFAULT_TTL_MINUTES}. */
    public static int normalizeTtl(Integer requested) {
        if (requested == null) {
            return DEFAULT_TTL_MINUTES;
        }
        return Math.min(Math.max(requested, MIN_TTL_MINUTES), MAX_TTL_MINUTES);
    }

    /** Приводит важность к известному набору; неизвестное значение → {@code INFO} (не ошибка ввода). */
    public static String normalizeSeverity(String severity) {
        if (severity == null) {
            return "INFO";
        }
        String normalized = severity.trim().toUpperCase(Locale.ROOT);
        return SEVERITIES.contains(normalized) ? normalized : "INFO";
    }

    /** Обрезает строку по длине (только края — служебные символы не вырезаются: текст показывается как есть). */
    public static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }
}
