package com.qmdm.dto;

import lombok.Data;

/**
 * Запрос на создание/обновление узла дерева групп, а также элемент экспорта/импорта.
 *
 * <p><b>Обратная совместимость.</b> В старых файлах экспорта полей {@code parentId}/
 * {@code parentName} нет — такой узел импортируется как корневой (поведение прежних версий).
 */
@Data
public class GroupRequest {
    private String name;
    private String description;
    private String color;

    /** Родитель в дереве; {@code null}/пусто — корень. */
    private String parentId;

    /**
     * Имя родителя — нужно <b>импорту</b>: в файле переносится читаемо, а связи восстанавливаются
     * по имени, если {@code parentId} не найден (импорт на другой базе).
     */
    private String parentName;

    /** Конфигурация по умолчанию для устройств узла (может быть {@code null}). */
    private String defaultConfigurationId;
}
