package com.qmdm.service;

import com.qmdm.dto.settings.MapSettingsDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Тесты настроек панели ({@link AppSettingsService}).
 *
 * <p>Проверяются: дефолт — <b>внешний</b> тайлсервер OpenStreetMap, устойчивость к
 * битым значениям в БД и валидация недоверенного ввода (запрет не-HTTP схем,
 * обязательные подстановки {@code {z}}/{@code {x}}/{@code {y}}) —
 * {@code 04-security-mdm.md} §2.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AppSettingsServiceTest {

    @Mock
    private AppSettingRepository repository;

    @InjectMocks
    private AppSettingsService service;

    private static AppSetting setting(String key, String value) {
        AppSetting s = new AppSetting();
        s.setKey(key);
        s.setValue(value);
        return s;
    }

    @Test
    @DisplayName("Без записей в БД отдаётся внешний тайлсервер OpenStreetMap (режим RASTER)")
    void defaultsToExternalOpenStreetMap() {
        when(repository.findById(anyString())).thenReturn(Optional.empty());

        MapSettingsDto dto = service.getMapSettings();

        assertEquals(AppSettingsService.KIND_RASTER, dto.getKind());
        assertEquals("https://tile.openstreetmap.org/{z}/{x}/{y}.png", dto.getTilesUrl());
        assertEquals(19, dto.getMaxNativeZoom());
        assertTrue(dto.getAttribution().contains("OpenStreetMap"));
    }

    @Test
    @DisplayName("Значения из БД имеют приоритет над дефолтом")
    void usesStoredValues() {
        when(repository.findById(AppSettingsService.KEY_MAP_TILES_URL))
                .thenReturn(Optional.of(setting(AppSettingsService.KEY_MAP_TILES_URL,
                        "https://maps.qrity.kz/styles/basic/{z}/{x}/{y}.png")));
        when(repository.findById(AppSettingsService.KEY_MAP_MAX_NATIVE_ZOOM))
                .thenReturn(Optional.of(setting(AppSettingsService.KEY_MAP_MAX_NATIVE_ZOOM, "14")));
        when(repository.findById(AppSettingsService.KEY_MAP_ATTRIBUTION))
                .thenReturn(Optional.of(setting(AppSettingsService.KEY_MAP_ATTRIBUTION, "&copy; OSM")));

        MapSettingsDto dto = service.getMapSettings();

        assertEquals("https://maps.qrity.kz/styles/basic/{z}/{x}/{y}.png", dto.getTilesUrl());
        assertEquals(14, dto.getMaxNativeZoom());
        assertEquals("&copy; OSM", dto.getAttribution());
    }

    @Test
    @DisplayName("Битое значение зума в БД не ломает раздел — используется дефолт")
    void fallsBackOnBrokenZoom() {
        when(repository.findById(AppSettingsService.KEY_MAP_TILES_URL))
                .thenReturn(Optional.of(setting(AppSettingsService.KEY_MAP_TILES_URL,
                        "https://tile.openstreetmap.org/{z}/{x}/{y}.png")));
        when(repository.findById(AppSettingsService.KEY_MAP_MAX_NATIVE_ZOOM))
                .thenReturn(Optional.of(setting(AppSettingsService.KEY_MAP_MAX_NATIVE_ZOOM, "not-a-number")));

        MapSettingsDto dto = service.getMapSettings();

        assertEquals(AppSettingsService.DEFAULT_MAX_NATIVE_ZOOM, dto.getMaxNativeZoom());
    }

    @Test
    @DisplayName("Сохранение валидного шаблона возвращает сохранённое значение")
    void savesValidTemplate() {
        // In-memory хранилище: сервис после save() перечитывает значение из репозитория.
        Map<String, AppSetting> store = new HashMap<>();
        when(repository.findById(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0, String.class))));
        when(repository.save(any(AppSetting.class))).thenAnswer(inv -> {
            AppSetting s = inv.getArgument(0);
            store.put(s.getKey(), s);
            return s;
        });

        MapSettingsDto request = new MapSettingsDto();
        request.setTilesUrl("  https://maps.qrity.kz/styles/basic/{z}/{x}/{y}.png  ");
        request.setMaxNativeZoom(14);
        request.setAttribution("&copy; OpenStreetMap contributors");

        MapSettingsDto saved = service.updateMapSettings(request);

        // Значение нормализуется (trim) перед сохранением.
        assertEquals("https://maps.qrity.kz/styles/basic/{z}/{x}/{y}.png", saved.getTilesUrl());
        assertEquals(14, saved.getMaxNativeZoom());
    }

    @Test
    @DisplayName("javascript:-схема отвергается (400) — защита от внедрения в карту")
    void rejectsNonHttpScheme() {
        MapSettingsDto request = new MapSettingsDto();
        request.setTilesUrl("javascript:alert(1)/{z}/{x}/{y}");

        assertThrows(ResponseStatusException.class, () -> service.updateMapSettings(request));
    }

    @Test
    @DisplayName("data:-схема отвергается (400)")
    void rejectsDataScheme() {
        MapSettingsDto request = new MapSettingsDto();
        request.setTilesUrl("data:image/png;base64,AAAA/{z}/{x}/{y}");

        assertThrows(ResponseStatusException.class, () -> service.updateMapSettings(request));
    }

    @Test
    @DisplayName("Шаблон без подстановок {z}/{x}/{y} отвергается (400)")
    void rejectsTemplateWithoutPlaceholders() {
        MapSettingsDto request = new MapSettingsDto();
        request.setTilesUrl("https://tile.openstreetmap.org/tiles");

        assertThrows(ResponseStatusException.class, () -> service.updateMapSettings(request));
    }

    @Test
    @DisplayName("Пустой URL отвергается (400)")
    void rejectsBlankUrl() {
        MapSettingsDto request = new MapSettingsDto();
        request.setTilesUrl("   ");

        assertThrows(ResponseStatusException.class, () -> service.updateMapSettings(request));
    }

    @Test
    @DisplayName("Отсутствие типа источника трактуется как RASTER (обратная совместимость)")
    void missingKindDefaultsToRaster() {
        MapSettingsDto request = new MapSettingsDto();
        request.setTilesUrl("https://tile.openstreetmap.org/{z}/{x}/{y}.png");

        assertEquals(AppSettingsService.KIND_RASTER, service.updateMapSettings(request).getKind());
    }

    @Test
    @DisplayName("Режим VECTOR сохраняет style.json без подстановок тайлов")
    void savesVectorStyle() {
        Map<String, AppSetting> store = new HashMap<>();
        when(repository.findById(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0, String.class))));
        when(repository.save(any(AppSetting.class))).thenAnswer(inv -> {
            AppSetting s = inv.getArgument(0);
            store.put(s.getKey(), s);
            return s;
        });

        MapSettingsDto request = new MapSettingsDto();
        request.setKind("VECTOR");
        request.setStyleUrl("  https://maps.qrity.kz/styles/basic/style.json  ");

        MapSettingsDto saved = service.updateMapSettings(request);

        // Значение нормализуется (trim) перед сохранением.
        assertEquals(AppSettingsService.KIND_VECTOR, saved.getKind());
        assertEquals("https://maps.qrity.kz/styles/basic/style.json", saved.getStyleUrl());
    }

    @Test
    @DisplayName("VECTOR без URL стиля отвергается (400)")
    void rejectsVectorWithoutStyleUrl() {
        MapSettingsDto request = new MapSettingsDto();
        request.setKind("VECTOR");
        request.setStyleUrl("   ");

        assertThrows(ResponseStatusException.class, () -> service.updateMapSettings(request));
    }

    @Test
    @DisplayName("VECTOR с javascript:-схемой в стиле отвергается (400)")
    void rejectsVectorWithNonHttpScheme() {
        MapSettingsDto request = new MapSettingsDto();
        request.setKind("VECTOR");
        request.setStyleUrl("javascript:alert(1)");

        assertThrows(ResponseStatusException.class, () -> service.updateMapSettings(request));
    }

    @Test
    @DisplayName("VECTOR с шаблоном тайлов вместо стиля отвергается (400)")
    void rejectsVectorWithTileTemplate() {
        MapSettingsDto request = new MapSettingsDto();
        request.setKind("VECTOR");
        request.setStyleUrl("https://maps.qrity.kz/styles/basic/{z}/{x}/{y}.png");

        assertThrows(ResponseStatusException.class, () -> service.updateMapSettings(request));
    }

    @Test
    @DisplayName("Неизвестный тип источника в БД не ломает раздел — используется RASTER")
    void fallsBackOnUnknownKind() {
        when(repository.findById(AppSettingsService.KEY_MAP_KIND))
                .thenReturn(Optional.of(setting(AppSettingsService.KEY_MAP_KIND, "SATURN")));

        MapSettingsDto dto = service.getMapSettings();

        assertEquals(AppSettingsService.KIND_RASTER, dto.getKind());
    }
}
