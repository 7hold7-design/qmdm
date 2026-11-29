package com.qmdm.service;

import com.qmdm.dto.settings.MapSettingsDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Несекретные настройки панели (таблица {@code app_settings}), изменяемые из UI.
 *
 * <p>Задача: URL тайлов карты ранее «запекался» в бандл на сборке frontend
 * (build-arg {@code VITE_MAP_TILES_URL}), поэтому смена источника карт требовала
 * пересборки образа. Теперь параметры читает панель через {@code GET /api/settings/map}
 * и меняет администратор в разделе «Настройки» — <b>без пересборки и перезапуска</b>.
 *
 * <p><b>Валидация</b> ({@code 04-security-mdm.md} §2): значение — недоверенный ввод,
 * поэтому проверяются схема URL и наличие подстановок {@code {z}}/{@code {x}}/{@code {y}}.
 * Ключи ограничены известным перечнем — произвольные строки в хранилище не попадают.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppSettingsService {

    /** Шаблон URL тайлов карты (хранится целиком, с подстановками). */
    public static final String KEY_MAP_TILES_URL = "map.tiles.url";

    /** Максимальный натуральный зум источника тайлов. */
    public static final String KEY_MAP_MAX_NATIVE_ZOOM = "map.tiles.maxNativeZoom";

    /** Атрибуция источника тайлов (ODbL для OSM). */
    public static final String KEY_MAP_ATTRIBUTION = "map.tiles.attribution";

    /** Тип источника карты: {@code RASTER} (растровые тайлы) или {@code VECTOR} (стиль MapLibre). */
    public static final String KEY_MAP_KIND = "map.style.kind";

    /** URL стиля MapLibre ({@code style.json}) для векторного режима. */
    public static final String KEY_MAP_STYLE_URL = "map.style.url";

    /** Тип источника по умолчанию — растровые тайлы (совместимо с прежним поведением). */
    public static final String KIND_RASTER = "RASTER";

    /** Векторный источник — стиль MapLibre (TileServer GL и аналоги). */
    public static final String KIND_VECTOR = "VECTOR";

    /**
     * Значения по умолчанию — <b>внешний публичный тайлсервер OpenStreetMap</b>.
     * Используются, если запись в БД отсутствует (например, миграция не применялась).
     */
    public static final String DEFAULT_TILES_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png";
    public static final int DEFAULT_MAX_NATIVE_ZOOM = 19;
    public static final String DEFAULT_ATTRIBUTION = "&copy; OpenStreetMap contributors";

    private final AppSettingRepository repository;

    /** Настройки карты для панели (с подстановкой значений по умолчанию). */
    @Transactional(readOnly = true)
    public MapSettingsDto getMapSettings() {
        MapSettingsDto dto = new MapSettingsDto();
        dto.setKind(readKind());
        dto.setTilesUrl(readOrDefault(KEY_MAP_TILES_URL, DEFAULT_TILES_URL));
        dto.setStyleUrl(readOrDefault(KEY_MAP_STYLE_URL, ""));
        dto.setMaxNativeZoom(readInt(KEY_MAP_MAX_NATIVE_ZOOM, DEFAULT_MAX_NATIVE_ZOOM));
        dto.setAttribution(readOrDefault(KEY_MAP_ATTRIBUTION, DEFAULT_ATTRIBUTION));
        return dto;
    }

    /**
     * Сохраняет настройки карты.
     *
     * <p>Проверяет пригодность источника по выбранному типу: для {@code RASTER}
     * шаблон обязан содержать {@code {z}}, {@code {x}}, {@code {y}}; для {@code VECTOR}
     * обязателен URL стиля {@code style.json}. При нарушении — {@code 400}
     * (без внутренних деталей).
     *
     * @throws ResponseStatusException 400 при непригодном источнике карты
     */
    @Transactional
    public MapSettingsDto updateMapSettings(MapSettingsDto request) {
        String kind = normalizeKind(request.getKind());
        String url = request.getTilesUrl() == null ? "" : request.getTilesUrl().trim();
        String styleUrl = request.getStyleUrl() == null ? "" : request.getStyleUrl().trim();

        if (KIND_VECTOR.equals(kind)) {
            validateStyleUrl(styleUrl);
        } else {
            validateTileTemplate(url);
        }

        int zoom = request.getMaxNativeZoom() == null
                ? DEFAULT_MAX_NATIVE_ZOOM
                : request.getMaxNativeZoom();
        String attribution = request.getAttribution() == null || request.getAttribution().isBlank()
                ? DEFAULT_ATTRIBUTION
                : request.getAttribution().trim();

        save(KEY_MAP_KIND, kind,
                "Тип источника карты панели: RASTER (растровые тайлы) или VECTOR (стиль MapLibre)");
        save(KEY_MAP_TILES_URL, url,
                "Шаблон URL растровых тайлов карты ({z}/{x}/{y}); по умолчанию — внешний OpenStreetMap");
        save(KEY_MAP_STYLE_URL, styleUrl,
                "URL стиля MapLibre (style.json) для векторного режима; в растровом режиме не используется");
        save(KEY_MAP_MAX_NATIVE_ZOOM, String.valueOf(zoom),
                "Натуральный максимальный зум источника тайлов (выше — тайлы растягиваются)");
        save(KEY_MAP_ATTRIBUTION, attribution,
                "Атрибуция источника тайлов (требование лицензии ODbL для данных OSM)");

        log.info("Map settings updated: kind={}, maxNativeZoom={}", kind, zoom);
        return getMapSettings();
    }

    /** Все несекретные настройки (для диагностики в разделе «Настройки»). */
    @Transactional(readOnly = true)
    public List<AppSetting> findAll() {
        return repository.findAll();
    }

    /**
     * Проверка шаблона тайлов: запрещены не-HTTP схемы, обязательны подстановки {z}/{x}/{y}.
     * Сообщения об ошибке не раскрывают внутренних деталей.
     */
    private void validateTileTemplate(String url) {
        if (url.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите шаблон URL тайлов");
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "URL тайлов должен начинаться с http:// или https://");
        }
        if (url.contains(" ") || url.contains("\t")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "URL тайлов не должен содержать пробелов");
        }
        for (String placeholder : List.of("{z}", "{x}", "{y}")) {
            if (!url.contains(placeholder)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Шаблон URL тайлов должен содержать " + placeholder);
            }
        }
    }

    /**
     * Проверка URL векторного стиля MapLibre ({@code style.json}).
     *
     * <p>Подстановки {@code {z}}/{@code {x}}/{@code {y}} здесь <b>запрещены</b>: стиль —
     * документ, описывающий источники и слои целиком, а не шаблон тайла. Это защищает
     * от копирования растрового шаблона в поле стиля (карта тогда молча осталась бы пустой).
     */
    private void validateStyleUrl(String styleUrl) {
        if (styleUrl.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Укажите URL стиля карты (style.json)");
        }
        if (!styleUrl.startsWith("http://") && !styleUrl.startsWith("https://")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "URL стиля должен начинаться с http:// или https://");
        }
        if (styleUrl.contains(" ") || styleUrl.contains("\t")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "URL стиля не должен содержать пробелов");
        }
        for (String placeholder : List.of("{z}", "{x}", "{y}")) {
            if (styleUrl.contains(placeholder)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "URL стиля не должен содержать " + placeholder
                                + " — укажите адрес style.json");
            }
        }
    }

    /** Тип источника из БД; неизвестное/пустое значение — растровые тайлы (совместимость). */
    private String readKind() {
        return normalizeKind(readOrDefault(KEY_MAP_KIND, KIND_RASTER));
    }

    /** Нормализация типа источника: {@code null}/пустое/неизвестное → {@code RASTER}. */
    private static String normalizeKind(String raw) {
        if (raw == null) return KIND_RASTER;
        String value = raw.trim().toUpperCase(Locale.ROOT);
        return KIND_VECTOR.equals(value) ? KIND_VECTOR : KIND_RASTER;
    }

    private void save(String key, String value, String description) {
        AppSetting setting = repository.findById(key).orElseGet(() -> {
            AppSetting created = new AppSetting();
            created.setKey(key);
            return created;
        });
        setting.setValue(value);
        setting.setDescription(description);
        setting.setUpdatedAt(OffsetDateTime.now());
        repository.save(setting);
    }

    private String readOrDefault(String key, String fallback) {
        return repository.findById(key)
                .map(AppSetting::getValue)
                .filter(v -> v != null && !v.isBlank())
                .orElse(fallback);
    }

    private int readInt(String key, int fallback) {
        try {
            return repository.findById(key)
                    .map(AppSetting::getValue)
                    .filter(v -> v != null && !v.isBlank())
                    .map(Integer::parseInt)
                    .filter(v -> v >= 1 && v <= 22)
                    .orElse(fallback);
        } catch (NumberFormatException ex) {
            // Битое значение в БД не должно ломать раздел карт — отдаём дефолт.
            log.warn("Invalid integer value for setting {}: fallback to {}", key, fallback);
            return fallback;
        }
    }

    /** Настройки карты в виде карты «ключ → значение» (для аудита, без секретов). */
    public Map<String, Object> describeMapSettings(MapSettingsDto dto) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("kind", dto.getKind());
        details.put("tilesUrl", dto.getTilesUrl());
        details.put("styleUrl", dto.getStyleUrl());
        details.put("maxNativeZoom", dto.getMaxNativeZoom());
        return details;
    }
}
