package com.qmdm.dto.deviceinfo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Запись истории изменений «Настроек приложений» (техдолг №45.3) — контракт панели (D18).
 *
 * <p>Значение {@code value} — то же, что устройство получает в {@code ServerConfig.applicationSettings}
 * (секретов здесь нет); для {@code changeType = REMOVED} оно {@code null}.
 */
@Data
public class AppSettingHistoryDto {

    private Long id;

    /** Номер устройства ({@code devices.device_id}). */
    private String deviceId;

    private String packageId;

    private String name;

    private String value;

    /** {@code FIRST_SEEN} | {@code CHANGED} | {@code REMOVED}. */
    private String changeType;

    /** {@code lastUpdate} с устройства (мс), клампится политикой снимка; может быть {@code 0}. */
    private Long reportedAt;

    /** «Стенное» время сервера (ISO-8601, без зоны) — момент обнаружения изменения. */
    private LocalDateTime detectedAt;
}
