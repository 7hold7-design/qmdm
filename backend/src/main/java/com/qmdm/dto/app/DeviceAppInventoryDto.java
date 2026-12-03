package com.qmdm.dto.app;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Снимок списка приложений устройства для панели:
 * {@code GET /api/devices/{deviceId}/apps}.
 *
 * <p>{@code truncated} обязателен: без него администратор решил бы, что на устройстве
 * больше ничего не установлено, тогда как список обрезан лимитом.
 */
@Data
public class DeviceAppInventoryDto {

    private Long id;

    /** {@code devices.device_id} (не UUID). */
    private String deviceId;

    /** Записи приложений. */
    private List<AppEntryDto> entries;

    /** Список обрезан по лимиту (UI обязан это показать). */
    private Boolean truncated;

    private LocalDateTime createdAt;
}
