package com.qmdm.service.message;

import com.qmdm.model.Command;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Чистая логика статистики рассылки: статусы команд → «показано / прочитано / ждёт / сбой».
 *
 * <p><b>Почему отдельный класс.</b> Панель показывает числа, по которым администратор принимает
 * решения («дошло ли объявление»), поэтому пересчёт в «понятные» категории проверяется
 * JVM-тестами, а не глазами: ошибка здесь — это выдуманное «доставлено».
 *
 * <p>Категории намеренно не пересекаются:
 * <ul>
 *   <li>{@code pending} — {@code PENDING} (в очереди) + {@code SENT} (забрал опрос, но показ не подтверждён);</li>
 *   <li>{@code delivered} — {@code DELIVERED} + {@code COMPLETED} (диалог был показан);</li>
 *   <li>{@code read} — только {@code COMPLETED} («Ознакомлен»);</li>
 *   <li>{@code failed} — {@code FAILED} + {@code EXPIRED} (в т.ч. отменённые и просроченные).</li>
 * </ul>
 */
public final class MessageStatsPolicy {

    private MessageStatsPolicy() {
    }

    /** Итог по одной рассылке. */
    public record Stats(int recipients, int pending, int delivered, int read, int failed) {
    }

    /**
     * Считает статистику по строкам агрегата {@code [messageId, status, count]}.
     *
     * @param messageId идентификатор рассылки
     * @param rows      результат {@code CommandRepository.countByStatusForMessages}
     */
    public static Stats fromCounts(String messageId, List<Object[]> rows) {
        Map<String, Long> byStatus = rows == null ? Map.of() : rows.stream()
                .filter(row -> row != null && row.length >= 3)
                .filter(row -> messageId == null || messageId.equals(row[0]))
                .collect(Collectors.toMap(
                        row -> row[1] == null ? "" : row[1].toString(),
                        row -> ((Number) row[2]).longValue(),
                        Long::sum));

        int pending = count(byStatus, Command.CommandStatus.PENDING) + count(byStatus, Command.CommandStatus.SENT);
        int delivered = count(byStatus, Command.CommandStatus.DELIVERED) + count(byStatus, Command.CommandStatus.COMPLETED);
        int read = count(byStatus, Command.CommandStatus.COMPLETED);
        int failed = count(byStatus, Command.CommandStatus.FAILED) + count(byStatus, Command.CommandStatus.EXPIRED);
        int recipients = pending + delivered + failed;
        return new Stats(recipients, pending, delivered, read, failed);
    }

    /** Статистика для набора рассылок: {@code messageId → Stats} (один запрос на страницу истории). */
    public static Map<String, Stats> statsByMessage(Collection<String> messageIds, List<Object[]> rows) {
        if (messageIds == null || messageIds.isEmpty()) {
            return Map.of();
        }
        return messageIds.stream()
                .collect(Collectors.toMap(id -> id, id -> fromCounts(id, rows), (a, b) -> a));
    }

    private static int count(Map<String, Long> byStatus, Command.CommandStatus status) {
        Long value = byStatus.get(status.name());
        return value == null ? 0 : value.intValue();
    }
}
