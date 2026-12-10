package com.qmdm.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Запрос «применить значение, сообщённое устройством, в конфигурацию» (D17, техдолг №45.2, вариант C).
 *
 * <p><b>Значения в запросе нет намеренно.</b> Источник — снимок {@code devices.info} (то, что реально
 * сообщило устройство): браузер не должен иметь возможности записать в конфигурацию произвольную строку
 * от имени администратора (`.clinerules/04-security-mdm.md` §2). Здесь только адрес настройки.
 */
@Data
public class ApplyReportedSettingRequest {

    @NotBlank
    @Size(max = 255)
    @Pattern(regexp = "^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$",
            message = "должен быть идентификатором Android-пакета")
    private String packageId;

    @NotBlank
    @Size(max = 64)
    @Pattern(regexp = "^[a-z][a-z0-9_]*$", message = "должно быть в формате lower_snake_case")
    private String name;
}
