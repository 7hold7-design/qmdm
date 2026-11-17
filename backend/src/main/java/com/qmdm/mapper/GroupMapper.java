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

    @Mapping(target = "deviceCount", ignore = true)
    GroupDTO toDto(Group group);
}
