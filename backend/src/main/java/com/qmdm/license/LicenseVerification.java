package com.qmdm.license;

import java.time.LocalDate;

/**
 * Итог проверки лицензии: исход, разобранные claims и границы срока.
 *
 * @param outcome    результат криптографической проверки
 * @param claims     разобранная полезная нагрузка (может быть {@code null}, если не разобралась)
 * @param validFrom  начало срока ({@code null}, если не определено)
 * @param validUntil окончание срока ({@code null}, если не определено)
 * @param message    краткое пояснение для лога/панели (без секретов)
 */
public record LicenseVerification(
        LicenseOutcome outcome,
        LicenseClaims claims,
        LocalDate validFrom,
        LocalDate validUntil,
        String message) {

    /** Проверка не прошла по подписи/формату/привязке. */
    public boolean isCryptographicallyValid() {
        return outcome == LicenseOutcome.OK;
    }

    public static LicenseVerification invalid(LicenseOutcome outcome, String message) {
        return new LicenseVerification(outcome, null, null, null, message);
    }
}
