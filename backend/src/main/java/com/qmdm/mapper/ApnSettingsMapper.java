package com.qmdm.mapper;

import com.qmdm.dto.hmdm.ApnSettings;
import com.qmdm.model.ConfigurationApn;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ConfigurationApn} → {@link ApnSettings} (контур устройства).
 *
 * <p>Все поля совпадают по имени; идентификатор записи и связь с конфигурацией
 * устройству не передаются.
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ApnSettingsMapper {

    ApnSettingsMapper INSTANCE = Mappers.getMapper(ApnSettingsMapper.class);

    ApnSettings toDto(ConfigurationApn apn);
}
