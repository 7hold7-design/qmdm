package com.qmdm.dto.app;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * Снимок установленных приложений, присылаемый устройством:
 * {@code PUT /rest/plugins/deviceapps/list/{number}} (ответ на команду {@code SCAN_APPS}).
 *
 * <p><b>Количество записей ограничено сервером</b> ({@link #MAX_ENTRIES}): на устройстве
 * легко набирается несколько сотен пакетов, и без лимита одно устройство раздуло бы и БД,
 * и панель. Устройство само обрезает список и ставит {@code truncated = true}.
 */
@Data
public class AppInventoryRequest {

    /** Жёсткий предел числа записей в одном снимке. */
    public static final int MAX_ENTRIES = 2000;

    /** Записи приложений. */
    @Valid
    @Size(max = MAX_ENTRIES, message = "Записей в списке приложений: не более " + MAX_ENTRIES)
    private List<AppEntryDto> entries;

    /** Список обрезан на устройстве по лимиту. */
    private Boolean truncated;
}
