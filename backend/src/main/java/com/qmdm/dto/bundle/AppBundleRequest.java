package com.qmdm.dto.bundle;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Создание/изменение пакета приложений. */
@Data
public class AppBundleRequest {

    /** Жёсткий предел числа приложений в пакете (защита от «залива» и разрастания UI). */
    public static final int MAX_ITEMS = 200;

    @NotBlank(message = "Не указано имя пакета")
    @Size(max = 255, message = "Имя пакета: не более 255 символов")
    private String name;

    @Size(max = 1000, message = "Описание: не более 1000 символов")
    private String description;

    @Valid
    @Size(max = MAX_ITEMS, message = "В пакете не более " + MAX_ITEMS + " приложений")
    private List<AppBundleItemRequest> items = new ArrayList<>();
}
