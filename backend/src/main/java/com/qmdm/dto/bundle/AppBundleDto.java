package com.qmdm.dto.bundle;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Пакет приложений (ответ панели). */
@Data
public class AppBundleDto {

    private String id;
    private String name;
    private String description;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** Число приложений в пакете (для списка — без загрузки состава). */
    private int itemCount;

    /** Состав пакета (может быть пустым в списочном ответе). */
    private List<AppBundleItemDto> items = new ArrayList<>();
}
