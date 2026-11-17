package com.qmdm.dto;

import com.qmdm.mapper.DeviceMapper;
import com.qmdm.model.Device;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.Map;

@Data
public class DeviceDTO {
    private String id;
    private String deviceId;
    private String name;
    private String model;
    private String manufacturer;
    private String androidVersion;
    private Integer apiLevel;
    private Device.DeviceStatus status;
    private LocalDateTime lastSeen;
    private LocalDateTime enrolledAt;
    private String groupId;
    private Map<String, String> properties;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String configurationId;
    private String info;
    private String detailedInfo;
    private Boolean locked;
    /** Индивидуальная причина блокировки устройства (приоритет над конфигурацией). */
    private String lockMessage;

    // ================= Результат оценки соответствия (B1.1, миграция V26) =================
    // Денормализация: фильтр/сортировка списка устройств не требует пересчёта.

    /** {@code OK} | {@code VIOLATION} | {@code UNKNOWN}; {@code null} — политика не применяется. */
    private String complianceStatus;

    /** Коды нарушений через запятую (например, {@code MIN_API_LEVEL,GPS_DISABLED}). */
    private String complianceViolations;

    /** Когда выполнялась последняя оценка соответствия. */
    private LocalDateTime complianceCheckedAt;

    /**
     * Обратная совместимость: делегирует в {@link DeviceMapper} (MapStruct).
     * Компилятор генерирует реализацию маппинга — имена полей сверяются на этапе сборки.
     */
    public static DeviceDTO fromEntity(Device device) {
        return DeviceMapper.INSTANCE.toDto(device);
    }
}
