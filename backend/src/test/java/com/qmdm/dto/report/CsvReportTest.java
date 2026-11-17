package com.qmdm.dto.report;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты формата CSV-экспорта ({@link CsvReport}).
 *
 * <p>Экранирование защищает от «инъекции формул» Excel: сообщения логов и имена
 * устройств приходят от недоверенного клиента ({@code 04-security-mdm.md} §2.6),
 * и значение вида {@code =cmd|...} не должно исполняться в Excel у администратора.
 */
class CsvReportTest {

    @Test
    @DisplayName("Значения начинаются с BOM, заголовок отделён CRLF, разделитель ';'")
    void buildsBomHeaderAndRows() {
        String csv = CsvReport.build(new String[]{"a", "b"}, List.<String[]>of(new String[]{"1", "2"}));

        assertEquals("\uFEFF\"a\";\"b\"\r\n\"1\";\"2\"\r\n", csv);
    }

    @Test
    @DisplayName("Формулы Excel нейтрализуются префиксом апострофа")
    void neutralizesSpreadsheetFormulas() {
        assertEquals("\"'=SUM(A1)\"", CsvReport.escape("=SUM(A1)"));
        assertEquals("\"'+1\"", CsvReport.escape("+1"));
        assertEquals("\"'-1\"", CsvReport.escape("-1"));
        assertEquals("\"'@x\"", CsvReport.escape("@x"));
        // Обычный текст не трогаем.
        assertEquals("\"log ok\"", CsvReport.escape("log ok"));
    }

    @Test
    @DisplayName("Внутренние кавычки удваиваются (корректность RFC 4180)")
    void escapesQuotes() {
        assertEquals("\"a\"\"b\"", CsvReport.escape("a\"b"));
    }

    @Test
    @DisplayName("null → пустое значение (без кавычек), а не 'null'")
    void nullBecomesEmpty() {
        assertEquals("", CsvReport.escape(null));
        String csv = CsvReport.build(new String[]{"a", "b"}, List.<String[]>of(new String[]{"x", null}));
        assertTrue(csv.contains("\"x\";\r\n"), "null-ячейка не создаёт колонку 'null'");
        assertTrue(csv.endsWith("\"x\";\r\n"));
    }

    @Test
    @DisplayName("Пустая строка экранируется как пустое значение, инъекция не пропускается")
    void emptyAndNewlineHandled() {
        assertEquals("\"\"", CsvReport.escape(""));
        // Многострочное сообщение остаётся внутри кавычек (разъезда колонок нет).
        assertEquals("\"line1\nline2\"", CsvReport.escape("line1\nline2"));
    }
}
