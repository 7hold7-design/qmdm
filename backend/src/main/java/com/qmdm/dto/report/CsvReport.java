package com.qmdm.dto.report;

/**
 * Единый формат CSV-экспорта отчётов.
 *
 * <p>Возвращаемое содержимое начинается с BOM (U+FEFF) — Excel корректно открывает
 * UTF-8 с кириллицей. Разделитель — {@code ;} (совместимо с русской локалью Excel).
 * Значения экранируются: оборачиваются в кавычки, внутренние кавычки удваиваются.
 */
public final class CsvReport {

    private static final String BOM = "\uFEFF";
    private static final String SEP = ";";

    private CsvReport() {
    }

    /** Формирует CSV: заголовок + строки. */
    public static String build(String[] header, java.util.List<String[]> rows) {
        StringBuilder sb = new StringBuilder(BOM);
        sb.append(join(header)).append("\r\n");
        for (String[] row : rows) {
            sb.append(join(row)).append("\r\n");
        }
        return sb.toString();
    }

    private static String join(String[] cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(SEP);
            sb.append(escape(cells[i]));
        }
        return sb.toString();
    }

    /** Экранирование значения для CSV (защита от «инъекции формул» и разъезда колонок). */
    public static String escape(String value) {
        if (value == null) return "";
        String v = value;
        // Формулы Excel (напр. log/сообщение начинается с =; +; -; @) — нейтрализуем.
        char first = v.isEmpty() ? ' ' : v.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@') {
            v = "'" + v;
        }
        v = v.replace("\"", "\"\"");
        return "\"" + v + "\"";
    }
}
