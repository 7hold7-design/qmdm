package com.qmdm.mapper;

import com.qmdm.dto.ConfigurationApnResponse;
import com.qmdm.model.ConfigurationApn;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ConfigurationApn} → {@link ConfigurationApnResponse} (контур панели).
 *
 * <p>Все поля совпадают по имени. {@code unmappedTargetPolicy = ERROR}: новое поле
 * ответа без пары в сущности сломает сборку, а не «молча останется null».
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ConfigurationApnMapper {

    ConfigurationApnMapper INSTANCE = Mappers.getMapper(ConfigurationApnMapper.class);

    ConfigurationApnResponse toResponse(ConfigurationApn apn);
}
