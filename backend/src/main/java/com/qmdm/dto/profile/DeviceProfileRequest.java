package com.qmdm.dto.profile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Создание/изменение профиля устройства.
 *
 * <p>Содержимое {@code settings} проверяется сервисом по белому списку
 * ({@code ProfileFieldRegistry}): Bean Validation не выражает «ключ из реестра и значение
 * в пределах своего типа» (§6a.1 {@code 02-server-backend.md} — валидация там, где её можно
 * выразить; остальное — сервисом).
 */
@Data
public class DeviceProfileRequest {

    @NotBlank(message = "Имя профиля обязательно")
    @Size(max = 255, message = "Имя профиля не длиннее 255 символов")
    private String name;

    @Size(max = 1000, message = "Описание не длиннее 1000 символов")
    private String description;

    /** {@code false} — профиль не применяется (назначения сохраняются). По умолчанию включён. */
    private Boolean enabled;

    /** field_key → значение; пустое значение = переопределение снимается. */
    private Map<String, String> settings = new LinkedHashMap<>();
}
