package com.qmdm.dto.app;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * Импорт выбранных приложений устройства в конфигурацию:
 * {@code POST /api/devices/{deviceId}/apps/import}.
 *
 * <p>Администратор выбирает приложения из показанного снимка; панель передаёт только
 * идентификаторы пакетов (и справочные имя/версию — они нужны, если приложения ещё нет в
 * каталоге). Целевая конфигурация задаётся явно: по умолчанию панель подставляет текущую
 * конфигурацию устройства, но администратор может выбрать другую.
 *
 * <p><b>Права.</b> Импорт меняет каталог приложений и конфигурацию, поэтому требует
 * {@code device:write}. Данные (имя/версия) считаются недоверенными и санитизируются.
 */
@Data
public class ImportAppsRequest {

    /** Жёсткий предел числа импортируемых за один раз приложений. */
    public static final int MAX_PACKAGES = 500;

    /** Целевая конфигурация (обязательна). */
    @NotBlank(message = "Не указана конфигурация для импорта")
    @Size(max = 255, message = "Идентификатор конфигурации: не более 255 символов")
    private String configurationId;

    /** Выбранные приложения (пакет обязателен, имя/версия — справочные). */
    @Valid
    @Size(max = MAX_PACKAGES, message = "За один раз можно импортировать не более " + MAX_PACKAGES + " приложений")
    private List<AppEntryDto> packages;
}
