package com.qmdm.dto.bundle;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Создание пакета из текущего состава приложений конфигурации. */
@Data
public class AppBundleFromConfigurationRequest {

    @NotBlank(message = "Не указано имя пакета")
    @Size(max = 255, message = "Имя пакета: не более 255 символов")
    private String name;

    @Size(max = 1000, message = "Описание: не более 1000 символов")
    private String description;
}
