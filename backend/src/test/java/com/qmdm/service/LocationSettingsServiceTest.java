package com.qmdm.service;

import com.qmdm.dto.settings.LocationSettingsDto;
import com.qmdm.repository.AppSettingRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Настройки геолокации/трека: дефолты при отсутствии записей и клампы при сохранении
 * (недоверенный ввод из панели — {@code 04-security-mdm.md} §2).
 */
class LocationSettingsServiceTest {

    private LocationSettingsService serviceWithEmptySettings() {
        AppSettingRepository repository = mock(AppSettingRepository.class);
        when(repository.findById(anyString())).thenReturn(Optional.empty());
        return new LocationSettingsService(repository);
    }

    @Test
    @DisplayName("Пустые app_settings → значения по умолчанию")
    void defaultsWhenSettingsAbsent() {
        LocationSettingsDto dto = serviceWithEmptySettings().getSettings();
        assertEquals(55, dto.getMaxPlausibleSpeedMps());
        assertEquals(100, dto.getMaxAccuracyM());
        assertEquals(60, dto.getLocationIntervalSec());
        assertEquals(0, dto.getLocationMinDistanceM());
        assertEquals(Boolean.FALSE, dto.getGpsOnly());
        assertEquals(150, dto.getTrackSpikeMinDeviationM());
        assertEquals(Boolean.FALSE, dto.getSuplEnabled());
        assertEquals(null, dto.getSuplHost());
        assertEquals(7275, dto.getSuplPort());
    }

    @Test
    @DisplayName("Значения вне диапазона зажимаются к границам")
    void clampsOutOfRangeValues() {
        LocationSettingsService service = serviceWithEmptySettings();
        LocationSettingsDto request = new LocationSettingsDto();
        request.setMaxPlausibleSpeedMps(1_000);      // -> 300
        request.setMaxAccuracyM(99_999);             // -> 10 000
        request.setLocationIntervalSec(1);           // -> 5
        request.setLocationMinDistanceM(99_999);     // -> 1 000
        request.setTrackSpikeMinDeviationM(99_999);  // -> 5 000
        request.setGpsOnly(true);

        LocationSettingsDto saved = service.update(request);
        assertEquals(300, saved.getMaxPlausibleSpeedMps());
        assertEquals(10_000, saved.getMaxAccuracyM());
        assertEquals(5, saved.getLocationIntervalSec());
        assertEquals(1_000, saved.getLocationMinDistanceM());
        assertEquals(5_000, saved.getTrackSpikeMinDeviationM());
        assertEquals(Boolean.TRUE, saved.getGpsOnly());
    }

    @Test
    @DisplayName("SUPL: порт зажимается к границам, хост нормализуется, пустое → null")
    void suplPortClampedAndHostNormalized() {
        LocationSettingsService service = serviceWithEmptySettings();
        LocationSettingsDto request = new LocationSettingsDto();
        request.setSuplEnabled(true);
        request.setSuplHost("  10.79.6.195  ");  // -> trim
        request.setSuplPort(70_000);             // -> 65 535

        LocationSettingsDto saved = service.update(request);
        assertEquals(Boolean.TRUE, saved.getSuplEnabled());
        assertEquals("10.79.6.195", saved.getSuplHost());
        assertEquals(65_535, saved.getSuplPort());

        LocationSettingsDto low = new LocationSettingsDto();
        low.setSuplPort(0);                      // -> 1
        assertEquals(1, service.update(low).getSuplPort());

        LocationSettingsDto emptyHost = new LocationSettingsDto();
        emptyHost.setSuplHost("   ");            // -> null
        assertEquals(null, service.update(emptyHost).getSuplHost());
    }

    @Test
    @DisplayName("Поле не задано (null) → сохраняется текущее значение")
    void nullFieldKeepsCurrentValue() {
        LocationSettingsService service = serviceWithEmptySettings();
        LocationSettingsDto saved = service.update(new LocationSettingsDto());
        assertEquals(55, saved.getMaxPlausibleSpeedMps());
        assertEquals(100, saved.getMaxAccuracyM());
        assertEquals(60, saved.getLocationIntervalSec());
        assertEquals(Boolean.FALSE, saved.getGpsOnly());
        assertEquals(150, saved.getTrackSpikeMinDeviationM());
    }

    @Test
    @DisplayName("describe() отдаёт все несекретные ключи для аудита")
    void describeHasAllKeys() {
        LocationSettingsService service = serviceWithEmptySettings();
        Map<String, Object> details = service.describe(service.getSettings());
        assertTrue(details.containsKey("maxPlausibleSpeedMps"));
        assertTrue(details.containsKey("trackSpikeMinDeviationM"));
        assertTrue(details.containsKey("maxAccuracyM"));
        assertTrue(details.containsKey("locationIntervalSec"));
        assertTrue(details.containsKey("locationMinDistanceM"));
        assertTrue(details.containsKey("gpsOnly"));
        assertTrue(details.containsKey("suplEnabled"));
        assertTrue(details.containsKey("suplHost"));
        assertTrue(details.containsKey("suplPort"));
    }
}
