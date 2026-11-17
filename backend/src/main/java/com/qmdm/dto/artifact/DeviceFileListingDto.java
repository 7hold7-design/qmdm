package com.qmdm.dto.artifact;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Снимок каталога устройства для панели (B3):
 * {@code GET /api/devices/{deviceId}/file-listings}.
 *
 * <p>{@code truncated} обязателен: без него администратор решил бы, что в каталоге
 * больше нет файлов, тогда как список обрезан лимитом.
 */
@Data
public class DeviceFileListingDto {

    private Long id;

    /** {@code devices.device_id} (не UUID). */
    private String deviceId;

    /** Каталог, который был запрошен. */
    private String path;

    /** Записи каталога. */
    private List<FileEntryDto> entries;

    /** Список обрезан по лимиту (UI обязан это показать). */
    private Boolean truncated;

    private LocalDateTime createdAt;
}
