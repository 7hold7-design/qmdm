package com.qmdm.license;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Тесты лимита абонентов (чистая логика). */
class LicenseLimitPolicyTest {

    @Test
    @DisplayName("Ниже лимита — можно, на пределе — можно, выше — нельзя")
    void boundaries() {
        assertTrue(LicenseLimitPolicy.canAddSubscriber(0, 10));
        assertTrue(LicenseLimitPolicy.canAddSubscriber(9, 10));
        assertFalse(LicenseLimitPolicy.canAddSubscriber(10, 10));
        assertFalse(LicenseLimitPolicy.canAddSubscriber(11, 10));
    }

    @Test
    @DisplayName("null/некорректный лимит — без ограничения")
    void nullLimitMeansUnlimited() {
        assertTrue(LicenseLimitPolicy.canAddSubscriber(1_000_000, null));
        assertTrue(LicenseLimitPolicy.canAddSubscriber(1_000_000, 0));
        assertFalse(LicenseLimitPolicy.isOverLimit(1_000_000, null));
    }

    @Test
    @DisplayName("Превышение лимита фиксируется")
    void overLimit() {
        assertTrue(LicenseLimitPolicy.isOverLimit(11, 10));
        assertFalse(LicenseLimitPolicy.isOverLimit(10, 10));
    }
}
