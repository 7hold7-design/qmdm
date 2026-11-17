package com.qmdm.dto;

import com.qmdm.mapper.GroupMapper;
import com.qmdm.model.Group;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class GroupDTO {
    private String id;
    private String name;
    private String description;
    private String color;
    private Long deviceCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /**
     * Обратная совместимость: делегирует в {@link GroupMapper} (MapStruct).
     * {@code deviceCount} проставляет {@code GroupService} отдельно.
     */
    public static GroupDTO fromEntity(Group group) {
        return GroupMapper.INSTANCE.toDto(group);
    }
}
