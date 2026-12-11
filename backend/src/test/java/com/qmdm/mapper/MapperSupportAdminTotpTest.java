package com.qmdm.mapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Правило «отсутствующее значение = не мешать» для kill-switch второго фактора (TOTP, V46).
 *
 * <p><b>Зачем.</b> {@code adminTotpAllowed} — «разрешающая» политика: если панель (или старый APK)
 * не прислала поле, устройство обязано получить {@code true}. Иначе второй фактор молча снялся бы
 * у всего парка при первом сохранении конфигурации из старой панели.
 */
class MapperSupportAdminTotpTest {

    @Test
    @DisplayName("boolOrTrue: отсутствующее значение трактуется как true")
    void nullMeansAllowed() {
        assertTrue(MapperSupport.boolOrTrue(null));
        assertTrue(MapperSupport.boolOrTrue(Boolean.TRUE));
    }

    @Test
    @DisplayName("boolOrTrue: явный false сохраняется (снятие второго фактора возможно)")
    void explicitFalseDisables() {
        assertFalse(MapperSupport.boolOrTrue(Boolean.FALSE));
        assertFalse(MapperSupport.boolOrTrue(false));
    }
}
