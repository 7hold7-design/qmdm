package com.qmdm.mapper;

import com.qmdm.dto.hmdm.Action;
import com.qmdm.model.ConfigurationAction;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ConfigurationAction} → {@link Action} (контур устройства).
 *
 * <p>Все поля совпадают по имени ({@code action}, {@code categories}, {@code packageId},
 * {@code activity}, {@code schemes}, {@code hosts}, {@code mimeTypes}).
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ActionMapper {

    ActionMapper INSTANCE = Mappers.getMapper(ActionMapper.class);

    Action toDto(ConfigurationAction action);
}
