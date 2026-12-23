package com.qmdm.service;

import com.qmdm.dto.settings.RetentionSettingsDto;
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
 * Единые политики хранения телеметрии (ретеншен) — «Хранение данных» в панели.
 *
 * <p><b>Зачем отдельный сервис.</b> Раньше сроки были разбросаны: часть на конфигурации,
 * часть — ключами {@code app_settings} в разных сервисах, а два журнала ({@code audit_log},
 * {@code push_history}) вообще не ротировались. Здесь — единая точка чтения сроков для всех
 * ретеншен-джобов, чтобы политика задавалась в одном месте и была видна администратору.
 *
 * <p><b>Совместимость.</b> Существующие ключи {@code alerts.retention.days},
 * {@code artifacts.retention.days}, {@code remote.session.retention.days} <b>переиспользуются</b>
 * (их значения на проде не теряются). Новые ключи {@code retention.*} вводятся миграцией V33.
 *
 * <p><b>Per-config приоритет.</b> Для {@code device_log} и подробной информации значения этого
 * сервиса — «по умолчанию»: если у конфигурации задано собственное значение, оно выигрывает
 * (нужно для разброса по парку).
 *
 * <p><b>Безопасный дефолт:</b> {@code 0} = «не удалять автоматически»; битое значение в БД
 * не ломает чтение (возвращается дефолт). Секретов нет — только числовые параметры.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetentionSettingsService {

    // ---- Новые ключи (миграция V33) ----
    public static final String KEY_LOCATION_DAYS = "retention.location.days";
    public static final String KEY_AUDIT_LOG_DAYS = "retention.audit.log.days";
    public static final String KEY_PUSH_HISTORY_DAYS = "retention.push.history.days";
    public static final String KEY_DEVICE_LOG_DAYS = "retention.device.log.days";
    public static final String KEY_DETAILED_INFO_DAYS = "retention.detailed.info.days";
    /** Срок хранения отозванных/просроченных refresh-токенов (V35). */
    public static final String KEY_REFRESH_TOKEN_DAYS = "retention.refresh.token.days";
    /** История изменений «Настроек приложений» (V54, №45.3). */
    public static final String KEY_APP_SETTINGS_HISTORY_DAYS = "retention.app.settings.history.days";

    /**
     * Сроки хранения рассылок сообщений и очереди команд (Этап 2 рассылки).
     *
     * <p>Ключи вводятся здесь (миграция не нужна: таблица {@code app_settings} уже есть, значения
     * создаются при сохранении формы). Дефолты — безопасные: 30 дней для терминальных команд
     * (иначе таблица растёт от каждой рассылки) и 90 дней для истории рассылок.
     */
    public static final String KEY_COMMAND_DAYS = "retention.command.days";
    public static final String KEY_MESSAGE_DAYS = "retention.message.days";

    private static final int DEFAULT_COMMAND_DAYS = 30;
    private static final int DEFAULT_MESSAGE_DAYS = 90;

    // ---- Переиспользуемые ключи (существующие сервисы) ----
    public static final String KEY_ALERT_DAYS = "alerts.retention.days";
    public static final String KEY_ARTIFACT_DAYS = "artifacts.retention.days";
    public static final String KEY_REMOTE_SESSION_DAYS = "remote.session.retention.days";

    /** Дефолты (совпадают со значениями миграции V33 и прежним поведением). */
    static final int DEFAULT_DEVICE_LOG_DAYS = 30;
    static final int DEFAULT_DETAILED_INFO_DAYS = 7;
    static final int DEFAULT_LOCATION_DAYS = 7;
    static final int DEFAULT_AUDIT_LOG_DAYS = 365;
    static final int DEFAULT_PUSH_HISTORY_DAYS = 90;
    static final int DEFAULT_ALERT_DAYS = 90;
    static final int DEFAULT_ARTIFACT_DAYS = 7;
    static final int DEFAULT_REMOTE_SESSION_DAYS = 30;
    /** Отозванные/просроченные refresh-токены храним недолго (V35). */
    static final int DEFAULT_REFRESH_TOKEN_DAYS = 30;
    /** История «Настроек приложений» (V54): по умолчанию 90 дней, как история push-сообщений. */
    static final int DEFAULT_APP_SETTINGS_HISTORY_DAYS = 90;

    private final AppSettingRepository repository;

    // ================= Чтение для панели =================

    @Transactional(readOnly = true)
    public RetentionSettingsDto getSettings() {
        RetentionSettingsDto dto = new RetentionSettingsDto();
        dto.setDeviceLogDays(readInt(KEY_DEVICE_LOG_DAYS, DEFAULT_DEVICE_LOG_DAYS, 0, 3650));
        dto.setDetailedInfoDays(readInt(KEY_DETAILED_INFO_DAYS, DEFAULT_DETAILED_INFO_DAYS, 0, 3650));
        dto.setLocationDays(readInt(KEY_LOCATION_DAYS, DEFAULT_LOCATION_DAYS, 0, 3650));
        dto.setAuditLogDays(readInt(KEY_AUDIT_LOG_DAYS, DEFAULT_AUDIT_LOG_DAYS, 0, 3650));
        dto.setPushHistoryDays(readInt(KEY_PUSH_HISTORY_DAYS, DEFAULT_PUSH_HISTORY_DAYS, 0, 3650));
        dto.setAlertDays(readInt(KEY_ALERT_DAYS, DEFAULT_ALERT_DAYS, 0, 3650));
        dto.setArtifactDays(readInt(KEY_ARTIFACT_DAYS, DEFAULT_ARTIFACT_DAYS, 0, 365));
        dto.setRemoteSessionDays(readInt(KEY_REMOTE_SESSION_DAYS, DEFAULT_REMOTE_SESSION_DAYS, 0, 3650));
        dto.setRefreshTokenDays(readInt(KEY_REFRESH_TOKEN_DAYS, DEFAULT_REFRESH_TOKEN_DAYS, 0, 3650));
        dto.setAppSettingsHistoryDays(
                readInt(KEY_APP_SETTINGS_HISTORY_DAYS, DEFAULT_APP_SETTINGS_HISTORY_DAYS, 0, 3650));
        dto.setCommandDays(readInt(KEY_COMMAND_DAYS, DEFAULT_COMMAND_DAYS, 0, 3650));
        dto.setMessageDays(readInt(KEY_MESSAGE_DAYS, DEFAULT_MESSAGE_DAYS, 0, 3650));
        return dto;
    }

    @Transactional
    public RetentionSettingsDto update(RetentionSettingsDto request) {
        save(KEY_DEVICE_LOG_DAYS, clamp(request.getDeviceLogDays(), DEFAULT_DEVICE_LOG_DAYS, 3650),
                "Срок хранения удалённых логов устройства по умолчанию (дни). Per-config log_retention_days имеет приоритет");
        save(KEY_DETAILED_INFO_DAYS, clamp(request.getDetailedInfoDays(), DEFAULT_DETAILED_INFO_DAYS, 3650),
                "Срок хранения снимков подробной информации по умолчанию (дни). Per-config detailed_info_retention_days имеет приоритет");
        save(KEY_LOCATION_DAYS, clamp(request.getLocationDays(), DEFAULT_LOCATION_DAYS, 3650),
                "Срок хранения точек геолокации (дни). 0 — не удалять");
        save(KEY_AUDIT_LOG_DAYS, clamp(request.getAuditLogDays(), DEFAULT_AUDIT_LOG_DAYS, 3650),
                "Срок хранения журнала аудита действий администратора (дни). 0 — не удалять");
        save(KEY_PUSH_HISTORY_DAYS, clamp(request.getPushHistoryDays(), DEFAULT_PUSH_HISTORY_DAYS, 3650),
                "Срок хранения истории push-сообщений (дни). 0 — не удалять");
        save(KEY_ALERT_DAYS, clamp(request.getAlertDays(), DEFAULT_ALERT_DAYS, 3650),
                "Срок хранения оповещений геозон (дни). 0 — не удалять");
        save(KEY_ARTIFACT_DAYS, clamp(request.getArtifactDays(), DEFAULT_ARTIFACT_DAYS, 365),
                "Срок хранения артефактов удалённой поддержки (дни). 0 — не удалять");
        save(KEY_REMOTE_SESSION_DAYS, clamp(request.getRemoteSessionDays(), DEFAULT_REMOTE_SESSION_DAYS, 3650),
                "Срок хранения записей о сессиях удалённого управления (дни). 0 — не удалять");
        save(KEY_REFRESH_TOKEN_DAYS, clamp(request.getRefreshTokenDays(), DEFAULT_REFRESH_TOKEN_DAYS, 3650),
                "Срок хранения отозванных/просроченных refresh-токенов панели (дни). 0 — не удалять");
        save(KEY_APP_SETTINGS_HISTORY_DAYS,
                clamp(request.getAppSettingsHistoryDays(), DEFAULT_APP_SETTINGS_HISTORY_DAYS, 3650),
                "Срок хранения истории изменений «Настроек приложений» (дни). 0 — не удалять");

        log.info("Retention settings updated (deviceLog={}, detailedInfo={}, location={}, auditLog={}, pushHistory={}, appSettingsHistory={})",
                request.getDeviceLogDays(), request.getDetailedInfoDays(), request.getLocationDays(),
                request.getAuditLogDays(), request.getPushHistoryDays(), request.getAppSettingsHistoryDays());
        save(KEY_COMMAND_DAYS, clamp(request.getCommandDays(), DEFAULT_COMMAND_DAYS, 3650),
                "Срок хранения завершённых команд устройств (дни). 0 — не удалять. PENDING-команды не удаляются никогда");
        save(KEY_MESSAGE_DAYS, clamp(request.getMessageDays(), DEFAULT_MESSAGE_DAYS, 3650),
                "Срок хранения истории рассылок сообщений администратора (дни). 0 — не удалять");
        return getSettings();
    }

    // ================= Чтение для джобов (горячий путь) =================

    /** Срок хранения точек геолокации (дни). {@code 0} — не удалять. */
    @Transactional(readOnly = true)
    public int getLocationDays() {
        return readInt(KEY_LOCATION_DAYS, DEFAULT_LOCATION_DAYS, 0, 3650);
    }

    /** Срок хранения журнала аудита (дни). {@code 0} — не удалять. */
    @Transactional(readOnly = true)
    public int getAuditLogDays() {
        return readInt(KEY_AUDIT_LOG_DAYS, DEFAULT_AUDIT_LOG_DAYS, 0, 3650);
    }

    /** Срок хранения истории push-сообщений (дни). {@code 0} — не удалять. */
    @Transactional(readOnly = true)
    public int getPushHistoryDays() {
        return readInt(KEY_PUSH_HISTORY_DAYS, DEFAULT_PUSH_HISTORY_DAYS, 0, 3650);
    }

    /** Срок хранения логов устройства по умолчанию (per-config может переопределить). */
    @Transactional(readOnly = true)
    public int getDeviceLogDays() {
        return readInt(KEY_DEVICE_LOG_DAYS, DEFAULT_DEVICE_LOG_DAYS, 0, 3650);
    }

    /** Срок хранения подробной информации по умолчанию (per-config может переопределить). */
    @Transactional(readOnly = true)
    public int getDetailedInfoDays() {
        return readInt(KEY_DETAILED_INFO_DAYS, DEFAULT_DETAILED_INFO_DAYS, 0, 3650);
    }

    /**
     * Срок хранения отозванных/просроченных refresh-токенов (дни). {@code 0} — не удалять.
     * Ключ вводится миграцией V35; значение задаётся дефолтом миграции (в UI пока не выведено).
     */
    @Transactional(readOnly = true)
    public int getRefreshTokenDays() {
        return readInt(KEY_REFRESH_TOKEN_DAYS, DEFAULT_REFRESH_TOKEN_DAYS, 0, 3650);
    }

    /** Срок хранения истории изменений «Настроек приложений» (дни). {@code 0} — не удалять. */
    @Transactional(readOnly = true)
    public int getAppSettingsHistoryDays() {
        return readInt(KEY_APP_SETTINGS_HISTORY_DAYS, DEFAULT_APP_SETTINGS_HISTORY_DAYS, 0, 3650);
    }

    /** Срок хранения завершённых команд устройств (дни). {@code 0} — не удалять. */
    @Transactional(readOnly = true)
    public int getCommandDays() {
        return readInt(KEY_COMMAND_DAYS, DEFAULT_COMMAND_DAYS, 0, 3650);
    }

    /** Срок хранения истории рассылок сообщений (дни). {@code 0} — не удалять. */
    @Transactional(readOnly = true)
    public int getMessageDays() {
        return readInt(KEY_MESSAGE_DAYS, DEFAULT_MESSAGE_DAYS, 0, 3650);
    }

    /** Настройки в виде карты «ключ → значение» (для аудита; секретов нет). */
    public Map<String, Object> describe(RetentionSettingsDto dto) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("deviceLogDays", dto.getDeviceLogDays());
        details.put("detailedInfoDays", dto.getDetailedInfoDays());
        details.put("locationDays", dto.getLocationDays());
        details.put("auditLogDays", dto.getAuditLogDays());
        details.put("pushHistoryDays", dto.getPushHistoryDays());
        details.put("alertDays", dto.getAlertDays());
        details.put("artifactDays", dto.getArtifactDays());
        details.put("remoteSessionDays", dto.getRemoteSessionDays());
        details.put("refreshTokenDays", dto.getRefreshTokenDays());
        details.put("appSettingsHistoryDays", dto.getAppSettingsHistoryDays());
        details.put("commandDays", dto.getCommandDays());
        details.put("messageDays", dto.getMessageDays());
        return details;
    }

    private void save(String key, int value, String description) {
        AppSetting setting = repository.findById(key).orElseGet(() -> {
            AppSetting created = new AppSetting();
            created.setKey(key);
            return created;
        });
        setting.setValue(String.valueOf(value));
        setting.setDescription(description);
        setting.setUpdatedAt(OffsetDateTime.now());
        repository.save(setting);
    }

    /** Кламп: {@code null}/битое — дефолт; отрицательное — 0 («не удалять»); выше max — max. */
    private static int clamp(Integer value, int fallback, int max) {
        if (value == null) return fallback;
        if (value < 0) return 0;
        return Math.min(value, max);
    }

    /** Чтение int с клампом диапазона: битое значение в БД не должно ломать ретеншен. */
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
