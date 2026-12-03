package com.qmdm.license;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Проверка криптографической части лицензии: формат, подпись Ed25519, привязка к установке.
 *
 * <p>Срок действия здесь <b>не</b> оценивается — это делает {@link LicenseService}
 * (льготный период и анти-откат часов). Такое разделение позволяет тестировать подпись
 * детерминированно, без привязки к текущей дате.
 *
 * <p>Сравнение подписей — через {@link java.security.Signature} (constant-time внутри
 * реализации Ed25519); несовпадение — {@link LicenseOutcome#INVALID_SIGNATURE}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LicenseVerifier {

    private final LicenseCrypto crypto;

    /**
     * Проверяет конверт лицензии.
     *
     * @param envelope            разобранный конверт
     * @param expectedFingerprint ожидаемый отпечаток установки (может быть {@code null},
     *                            если привязка не требуется)
     * @return итог проверки (никогда не {@code null})
     */
    public LicenseVerification verify(LicenseEnvelope envelope, String expectedFingerprint) {
        if (envelope == null || envelope.getClaims() == null) {
            return LicenseVerification.invalid(LicenseOutcome.MALFORMED, "Лицензия пуста или не содержит данных");
        }
        if (envelope.getV() != LicenseEnvelope.FORMAT_VERSION) {
            return LicenseVerification.invalid(LicenseOutcome.UNSUPPORTED_FORMAT,
                    "Неподдерживаемая версия формата лицензии: " + envelope.getV());
        }

        LicenseClaims claims = envelope.getClaims();
        // Обязательные поля (без них подпись бессмысленна и логика неполна).
        if (isBlank(claims.getLicenseId()) || isBlank(claims.getCustomer())) {
            return LicenseVerification.invalid(LicenseOutcome.MALFORMED,
                    "В лицензии отсутствует идентификатор или заказчик");
        }
        if (claims.getMaxSubscribers() == null || claims.getMaxSubscribers() <= 0) {
            return LicenseVerification.invalid(LicenseOutcome.MALFORMED,
                    "В лицензии некорректный лимит абонентов");
        }
        if (hasControlCharacters(claims)) {
            return LicenseVerification.invalid(LicenseOutcome.MALFORMED,
                    "В лицензии недопустимые управляющие символы");
        }

        // Подпись.
        if (isBlank(envelope.getSig())) {
            return LicenseVerification.invalid(LicenseOutcome.INVALID_SIGNATURE, "Лицензия не подписана");
        }
        if (!crypto.isPublicKeyConfigured()) {
            return LicenseVerification.invalid(LicenseOutcome.MALFORMED,
                    "Публичный ключ лицензирования не настроен");
        }
        String canonical = LicenseCanonicalizer.canonicalString(claims);
        if (!crypto.verifyEd25519(canonical, envelope.getSig())) {
            return LicenseVerification.invalid(LicenseOutcome.INVALID_SIGNATURE,
                    "Подпись лицензии недействительна");
        }

        // Привязка к установке.
        if (expectedFingerprint != null && !expectedFingerprint.isBlank()) {
            String bound = claims.getInstanceFingerprint();
            if (isBlank(bound) || !bound.trim().equalsIgnoreCase(expectedFingerprint.trim())) {
                return LicenseVerification.invalid(LicenseOutcome.FINGERPRINT_MISMATCH,
                        "Лицензия выдана для другой установки");
            }
        }

        LocalDates dates = parseDates(claims);
        if (dates == null) {
            return LicenseVerification.invalid(LicenseOutcome.MALFORMED,
                    "В лицензии некорректные даты срока действия");
        }
        return new LicenseVerification(LicenseOutcome.OK, claims, dates.from, dates.until,
                "Лицензия действительна");
    }

    /** Разбор дат; {@code null}, если формат неверен или границы перепутаны. */
    private LocalDates parseDates(LicenseClaims claims) {
        try {
            java.time.LocalDate from = java.time.LocalDate.parse(claims.getValidFrom());
            java.time.LocalDate until = java.time.LocalDate.parse(claims.getValidUntil());
            if (until.isBefore(from)) {
                return null;
            }
            return new LocalDates(from, until);
        } catch (Exception e) {
            return null;
        }
    }

    private record LocalDates(java.time.LocalDate from, java.time.LocalDate until) {
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /** Управляющие символы запрещены: они позволили бы «склеить» строки канонизации. */
    private static boolean hasControlCharacters(LicenseClaims c) {
        for (String s : new String[]{c.getLicenseId(), c.getCustomer(), c.getIssuedAt(),
                c.getValidFrom(), c.getValidUntil(), c.getInstanceFingerprint(), c.getNotes()}) {
            if (s == null) {
                continue;
            }
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch < 0x20 || ch == 0x7F) {
                    return true;
                }
            }
        }
        if (c.getFeatures() != null) {
            for (String f : c.getFeatures()) {
                if (f == null) {
                    continue;
                }
                for (int i = 0; i < f.length(); i++) {
                    char ch = f.charAt(i);
                    if (ch < 0x20 || ch == 0x7F) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
