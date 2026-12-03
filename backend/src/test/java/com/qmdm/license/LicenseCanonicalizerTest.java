package com.qmdm.license;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Тесты канонического представления claims (детерминизм подписи). */
class LicenseCanonicalizerTest {

    private static LicenseClaims claims(String features) {
        LicenseClaims c = new LicenseClaims();
        c.setLicenseId("LIC-1");
        c.setCustomer("ТОО Ромашка");
        c.setIssuedAt("2026-01-01");
        c.setValidFrom("2026-01-01");
        c.setValidUntil("2027-01-01");
        c.setMaxSubscribers(100);
        c.setInstanceFingerprint("inst-1");
        if (features != null) {
            c.setFeatures(List.of(features.split(",")));
        }
        return c;
    }

    @Test
    @DisplayName("Каноническая строка детерминирована и начинается с префикса формата")
    void deterministic() {
        String a = LicenseCanonicalizer.canonicalString(claims("a,b"));
        String b = LicenseCanonicalizer.canonicalString(claims("a,b"));
        assertEquals(a, b);
        assertTrue(a.startsWith(LicenseCanonicalizer.PREFIX + "\n"));
    }

    @Test
    @DisplayName("Порядок функций не влияет на подпись (сортировка)")
    void featureOrderIrrelevant() {
        assertEquals(
                LicenseCanonicalizer.canonicalString(claims("a,b,c")),
                LicenseCanonicalizer.canonicalString(claims("c,a,b")));
    }

    @Test
    @DisplayName("Изменение лимита/заказчика меняет строку (подпись сломается)")
    void sensitiveToFields() {
        LicenseClaims base = claims("a");
        LicenseClaims other = claims("a");
        other.setMaxSubscribers(200);
        assertNotEquals(LicenseCanonicalizer.canonicalString(base),
                LicenseCanonicalizer.canonicalString(other));

        LicenseClaims other2 = claims("a");
        other2.setCustomer("Другой заказчик");
        assertNotEquals(LicenseCanonicalizer.canonicalString(base),
                LicenseCanonicalizer.canonicalString(other2));
    }
}
