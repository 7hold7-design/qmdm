package com.qmdm.service;

import com.qmdm.dto.settings.ArtifactSettingsDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Настройки артефактов удалённой поддержки (B3): несекретные эксплуатационные параметры.
 *
 * <p>Срок хранения и лимит размера хранятся в {@code app_settings}, поэтому меняются из
 * раздела «Настройки» без пересборки образа. Каталог хранения настраивается окружением
 * ({@code qmdm.artifacts.storage-dir}) и в БД не лежит: это конфигурация контура, а не
 * пользовательский параметр.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArtifactSettingsService {

    /** Срок хранения артефактов (дни). */
    public static final String KEY_RETENTION_DAYS = "artifacts.retention.days";

    /** Максимальный размер одного артефакта (МБ). */
    public static final String KEY_MAX_FILE_MB = "artifacts.max.file.mb";

    /** Дефолт срока хранения (дни) — безопасное значение по решению владельца. */
    static final int DEFAULT_RETENTION_DAYS = 7;

    /** Дефолт лимита размера (МБ). */
    static final int DEFAULT_MAX_FILE_MB = 25;

    private final AppSettingRepository repository;

    /** Текущие настройки артефактов для панели. */
    @Transactional(readOnly = true)
    public ArtifactSettingsDto getSettings() {
        ArtifactSettingsDto dto = new ArtifactSettingsDto();
        dto.setRetentionDays(readInt(KEY_RETENTION_DAYS, DEFAULT_RETENTION_DAYS, 0, 365));
        dto.setMaxFileMb(readInt(KEY_MAX_FILE_MB, DEFAULT_MAX_FILE_MB, 1, 200));
        return dto;
    }

    /** Быстрое чтение срока хранения (горячий путь ретеншена — без сборки DTO). */
    @Transactional(readOnly = true)
    public int getRetentionDays() {
        return readInt(KEY_RETENTION_DAYS, DEFAULT_RETENTION_DAYS, 0, 365);
    }

    /** Лимит размера артефакта в байтах (используется при выдаче токена и при выгрузке). */
    @Transactional(readOnly = true)
    public long getMaxFileBytes() {
        return readInt(KEY_MAX_FILE_MB, DEFAULT_MAX_FILE_MB, 1, 200) * 1024L * 1024L;
    }

    /** Сохраняет настройки (дефолты подставляются на месте пустых значений). */
    @Transactional
    public ArtifactSettingsDto update(ArtifactSettingsDto request) {
        int retention = request.getRetentionDays() == null
                ? DEFAULT_RETENTION_DAYS : request.getRetentionDays();
        int maxFile = request.getMaxFileMb() == null
                ? DEFAULT_MAX_FILE_MB : request.getMaxFileMb();

        save(KEY_RETENTION_DAYS, String.valueOf(retention),
                "Срок хранения артефактов удалённой поддержки (дни). 0 — не удалять автоматически");
        save(KEY_MAX_FILE_MB, String.valueOf(maxFile),
                "Максимальный размер одного артефакта (МБ) — защита от залива хранилища");

        log.info("Artifact settings updated: retentionDays={}, maxFileMb={}", retention, maxFile);
        return getSettings();
    }

    /** Настройки в виде карты «ключ → значение» (для аудита; секретов нет). */
    public Map<String, Object> describe(ArtifactSettingsDto dto) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("retentionDays", dto.getRetentionDays());
        details.put("maxFileMb", dto.getMaxFileMb());
        return details;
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

    /** Чтение int с клампом диапазона: битое значение в БД не должно ломать раздел. */
    private int readInt(String key, int fallback, int min, int max) {
        try {
            return repository.findById(key)
                    .map(AppSetting::getValue)
                    .filter(v -> v != null && !v.isBlank())
                    .map(v -> Integer.parseInt(v.trim()))
                    .filter(v -> v >= min && v <= max)
                    .orElse(fallback);
        } catch (NumberFormatException ex) {
            log.warn("Invalid integer value for setting {}: fallback to {}", key, fallback);
            return fallback;
        }
    }
}
