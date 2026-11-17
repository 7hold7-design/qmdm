package com.qmdm.mapper;

import com.qmdm.dto.ApplicationResponse;
import com.qmdm.model.Application;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link Application} → {@link ApplicationResponse}.
 *
 * <p>Единственное расхождение имён: {@code pkg} (сущность) → {@code packageName} (DTO).
 * Остальные поля совпадают по имени.
 */
@Mapper(componentModel = "default")
public interface ApplicationMapper {

    ApplicationMapper INSTANCE = Mappers.getMapper(ApplicationMapper.class);

    @Mapping(target = "packageName", source = "pkg")
    ApplicationResponse toResponse(Application application);
}
