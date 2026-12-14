package com.qmdm.dto.profile;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Профиль устройства для панели: метаданные, значения-переопределения и счётчики назначений.
 *
 * <p>Значение {@code null}/пустое в {@code settings} означает «поле не задано» — такого ключа в
 * ответе не будет вовсе.
 */
@Data
public class DeviceProfileDto {

    private String id;
    private String name;
    private String description;
    private Boolean enabled;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** field_key → значение (только разрешённые поля реестра). */
    private Map<String, String> settings = new LinkedHashMap<>();

    /** Сколько узлов дерева используют профиль. */
    private long groupCount;

    /** Сколько устройств использует профиль. */
    private long deviceCount;

    /** Профиль содержит опасные поля: назначается только на отдельное устройство (подсказка UI). */
    private boolean dangerous;

    /** Сколько элементов коллекций задано (для строки списка). */
    private int collectionCount;

    /**
     * Элементы коллекций профиля (Phase 3): приложения, файлы, APN, действия, настройки приложений.
     * Возвращаются вместе с профилем — иначе форма редактирования не знала бы о них и затёрла бы
     * набор при сохранении (коллекции сохраняются полной заменой).
     */
    private List<ProfileCollectionItemDto> collections = new ArrayList<>();
}
