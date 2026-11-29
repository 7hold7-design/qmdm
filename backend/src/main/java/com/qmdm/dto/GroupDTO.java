package com.qmdm.dto;

import com.qmdm.mapper.GroupMapper;
import com.qmdm.model.Group;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Узел дерева групп (компания/проект) для панели.
 *
 * <p>Дерево отдаётся <b>плоским списком</b> с {@code parentId} + производными полями
 * ({@code parentName}, {@code path}, {@code children}): панель строит дерево сама, а контракт
 * остаётся обратно совместимым (старые поля не менялись). Вычисляемые поля проставляет
 * {@code GroupService} — из сущности они не приходят (см. {@link GroupMapper}).
 */
@Data
public class GroupDTO {
    private String id;
    private String name;
    private String description;
    private String color;

    /** Родитель в дереве; {@code null} — корень. */
    private String parentId;

    /** Имя родителя для UI; {@code null} — корень. */
    private String parentName;

    /** Путь от корня: {@code ["My Company", "Sales Devices"]} — хлебные крошки и поиск. */
    private List<String> path;

    /** Конфигурация по умолчанию для устройств, разворачиваемых в этот узел. */
    private String defaultConfigurationId;

    /** Имя конфигурации по умолчанию (для UI); {@code null}, если не задана. */
    private String defaultConfigurationName;

    /** Устройств непосредственно в узле. */
    private Long deviceCount;

    /** Устройств в узле и всех подгруппах (включая сам узел). */
    private Long subtreeDeviceCount;

    /** Прямые дети узла — панель рисует дерево без повторных запросов. */
    private List<GroupChildDTO> children;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /**
     * Обратная совместимость: делегирует в {@link GroupMapper} (MapStruct).
     * Вычисляемые поля ({@code deviceCount}, {@code path}, …) проставляет {@code GroupService}.
     */
    public static GroupDTO fromEntity(Group group) {
        return GroupMapper.INSTANCE.toDto(group);
    }
}
