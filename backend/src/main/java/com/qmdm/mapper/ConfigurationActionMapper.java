package com.qmdm.mapper;

import com.qmdm.dto.ConfigurationActionResponse;
import com.qmdm.model.ConfigurationAction;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ConfigurationAction} → {@link ConfigurationActionResponse}.
 *
 * <p>Все поля совпадают по имени ({@code id}, {@code action}, {@code categories},
 * {@code packageId}, {@code activity}, {@code schemes}, {@code hosts}, {@code mimeTypes}).
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ConfigurationActionMapper {

    ConfigurationActionMapper INSTANCE = Mappers.getMapper(ConfigurationActionMapper.class);

    ConfigurationActionResponse toResponse(ConfigurationAction action);
}
