package com.qmdm.dto.app;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Результат импорта приложений в конфигурацию (ответ
 * {@code POST /api/devices/{deviceId}/apps/import}).
 *
 * <p>Панель показывает сводку: сколько приложений создано в каталоге, сколько привязано к
 * конфигурации и сколько пропущено (уже привязаны или невалидный пакет). {@code errors} —
 * короткие пояснения по пропущенным (без значений, которые могли бы быть секретами).
 */
@Data
public class ImportAppsResult {

    /** Целевая конфигурация (эхо запроса). */
    private String configurationId;

    /** Имя целевой конфигурации (человекочитаемо, для сводки и аудита). */
    private String configurationName;

    /** Сколько новых записей создано в каталоге приложений. */
    private int created;

    /** Сколько приложений привязано к конфигурации (новые привязки). */
    private int attached;

    /** Сколько пропущено (уже привязаны / невалидный пакет / дубликат в запросе). */
    private int skipped;

    /** Пояснения по пропущенным записям. */
    private List<String> errors = new ArrayList<>();
}
