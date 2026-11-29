package com.qmdm.mapper;

import com.qmdm.dto.GroupDTO;
import com.qmdm.model.Group;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link Group} → {@link GroupDTO}.
 *
 * <p>{@code deviceCount} в DTO не приходит из сущности — его проставляет
 * {@code GroupService} (подсчёт устройств в группе), поэтому здесь поле игнорируется.
 */
@Mapper(componentModel = "default")
public interface GroupMapper {

    GroupMapper INSTANCE = Mappers.getMapper(GroupMapper.class);

    /**
     * Сущность → DTO. {@code id/name/description/color/parentId/defaultConfigurationId/
     * createdAt/updatedAt} переносятся автоматически (имена совпадают).
     *
     * <p>Игнорируемые поля — <b>вычисляемые</b>: их проставляет {@code GroupService}
     * (счётчики устройств, имя родителя, путь и дети строятся по дереву).
     */
    @Mapping(target = "deviceCount", ignore = true)
    @Mapping(target = "subtreeDeviceCount", ignore = true)
    @Mapping(target = "parentName", ignore = true)
    @Mapping(target = "path", ignore = true)
    @Mapping(target = "defaultConfigurationName", ignore = true)
    @Mapping(target = "children", ignore = true)
    GroupDTO toDto(Group group);
}
