package com.qmdm.dto.profile;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Готовый профиль-шаблон (PT1): типовые задачи, которые администратор иначе собирал бы вручную.
 *
 * <p>Шаблон — <b>обычный набор полей</b>, а не отдельная сущность: он лишь наполняет форму, и
 * дальше профиль живёт по общим правилам (включая запрет опасных полей вне уровня устройства).
 */
@Data
public class ProfileTemplateDto {

    private String key;
    private String name;
    private String description;

    /** Шаблон содержит опасные поля (создание требует ADMIN и подтверждения). */
    private boolean dangerous;

    /** Поля шаблона (только переопределения). */
    private Map<String, String> settings = new LinkedHashMap<>();

    /** Элементы коллекций шаблона (обычно пусто: шаблон задаёт настройки). */
    private java.util.List<ProfileCollectionItemDto> collections = new java.util.ArrayList<>();
}
