package com.qmdm.service.message;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты статистики рассылки (чистая логика, без Spring и БД).
 *
 * <p>Проверяется главное: категории не пересекаются и «доставлено» не завышается — панель по этим
 * числам отвечает на вопрос «дошло ли объявление», и выдуманное число здесь дороже отсутствующего.
 */
class MessageStatsPolicyTest {

    private static Object[] row(String messageId, String status, long count) {
        return new Object[]{messageId, status, count};
    }

    @Test
    void mapsStatusesToNonOverlappingCategories() {
        List<Object[]> rows = List.of(
                row("m1", "PENDING", 3),
                row("m1", "SENT", 2),
                row("m1", "DELIVERED", 4),
                row("m1", "COMPLETED", 5),
                row("m1", "FAILED", 1),
                row("m1", "EXPIRED", 2));

        MessageStatsPolicy.Stats stats = MessageStatsPolicy.fromCounts("m1", rows);

        assertEquals(5, stats.pending());      // PENDING + SENT — ещё не показано
        assertEquals(9, stats.delivered());    // DELIVERED + COMPLETED
        assertEquals(5, stats.read());         // только COMPLETED
        assertEquals(3, stats.failed());       // FAILED + EXPIRED
        assertEquals(17, stats.recipients());  // сумма всех категорий
    }

    @Test
    void ignoresOtherMessagesAndEmptyRows() {
        List<Object[]> rows = List.of(
                row("m1", "COMPLETED", 2),
                row("m2", "COMPLETED", 100));

        MessageStatsPolicy.Stats stats = MessageStatsPolicy.fromCounts("m1", rows);

        assertEquals(2, stats.delivered());
        assertEquals(2, stats.read());
    }

    @Test
    void nullRowsGiveZeroStats() {
        MessageStatsPolicy.Stats stats = MessageStatsPolicy.fromCounts("m1", null);
        assertEquals(0, stats.recipients());
        assertEquals(0, stats.delivered());
    }

    @Test
    void statsByMessageSplitsBuckets() {
        List<Object[]> rows = List.of(
                row("m1", "COMPLETED", 1),
                row("m2", "PENDING", 7));

        Map<String, MessageStatsPolicy.Stats> byMessage =
                MessageStatsPolicy.statsByMessage(new ArrayList<>(List.of("m1", "m2")), rows);

        assertEquals(1, byMessage.get("m1").read());
        assertEquals(7, byMessage.get("m2").pending());
        assertEquals(0, byMessage.get("m2").read());
    }

    @Test
    void statsByMessageWithoutIdsIsEmpty() {
        List<String> noIds = new ArrayList<>();
        // Явный тип строк: `List.of(row(...))` с одним массивом трактуется как varargs Object.
        List<Object[]> rows = new ArrayList<>();
        rows.add(row("m1", "PENDING", 1));
        assertTrue(MessageStatsPolicy.statsByMessage(noIds, rows).isEmpty());
    }
}
