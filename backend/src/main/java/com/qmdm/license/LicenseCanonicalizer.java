package com.qmdm.license;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Каноническое (детерминированное) представление {@link LicenseClaims} для подписи.
 *
 * <p><b>Зачем.</b> Подпись — это функция от байтов. Чтобы одна и та же лицензия давала
 * одинаковую строку у вендора (выпуск, приватный ключ) и у продукта (проверка, публичный
 * ключ), формат должен быть строго детерминированным. JSON для этого неудобен
 * (порядок ключей, пробелы, экранирование), поэтому используется простой построчный формат
 * с фиксированным порядком полей и разделителем {@code \n}.
 *
 * <p><b>Формат (версия 1):</b>
 * <pre>
 * QMDM-LIC-v1
 * &lt;licenseId&gt;
 * &lt;customer&gt;
 * &lt;issuedAt&gt;
 * &lt;validFrom&gt;
 * &lt;validUntil&gt;
 * &lt;maxSubscribers&gt;
 * &lt;features, отсортированные, через запятую&gt;
 * &lt;instanceFingerprint&gt;      (последняя строка, без завершающего \n)
 * </pre>
 *
 * <p>Правила: {@code null} → пустая строка; {@code features} сортируются и приводятся к
 * нижнему регистру (устойчивость к порядку); управляющие символы и переводы строк в полях
 * запрещены (валидируются при разборе, см. {@link LicenseVerifier}) — иначе один и тот же
 * смысл давал бы разные строки.
 */
public final class LicenseCanonicalizer {

    /** Префикс формата — защищает от подмены «чужой» подписью другого назначения. */
    public static final String PREFIX = "QMDM-LIC-v1";

    private LicenseCanonicalizer() {
    }

    /** Каноническая строка для подписи/проверки. */
    public static String canonicalString(LicenseClaims claims) {
        StringBuilder sb = new StringBuilder();
        sb.append(PREFIX).append('\n');
        sb.append(nullToEmpty(claims.getLicenseId())).append('\n');
        sb.append(nullToEmpty(claims.getCustomer())).append('\n');
        sb.append(nullToEmpty(claims.getIssuedAt())).append('\n');
        sb.append(nullToEmpty(claims.getValidFrom())).append('\n');
        sb.append(nullToEmpty(claims.getValidUntil())).append('\n');
        sb.append(claims.getMaxSubscribers() == null ? "" : String.valueOf(claims.getMaxSubscribers()))
                .append('\n');
        sb.append(normalizedFeatures(claims.getFeatures())).append('\n');
        sb.append(nullToEmpty(claims.getInstanceFingerprint()));
        return sb.toString();
    }

    /** Отсортированный CSV-список функций в нижнем регистре (или пустая строка). */
    private static String normalizedFeatures(List<String> features) {
        if (features == null || features.isEmpty()) {
            return "";
        }
        List<String> normalized = new ArrayList<>();
        for (String f : features) {
            if (f != null && !f.isBlank()) {
                normalized.add(f.trim().toLowerCase(Locale.ROOT));
            }
        }
        normalized.sort(String::compareTo);
        return String.join(",", normalized);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
