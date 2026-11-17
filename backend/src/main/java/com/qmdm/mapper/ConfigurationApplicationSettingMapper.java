package com.qmdm.mapper;

import com.qmdm.dto.ConfigurationApplicationSettingResponse;
import com.qmdm.model.ConfigurationApplicationSetting;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ConfigurationApplicationSetting} → {@link ConfigurationApplicationSettingResponse}.
 *
 * <p>Переименования под имена DTO: {@code name} → {@code settingName},
 * {@code type} → {@code settingType}, {@code value} → {@code settingValue},
 * {@code readonly} → {@code readOnly}. {@code packageId}/{@code id}/{@code lastUpdate} — по имени.
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ConfigurationApplicationSettingMapper {

    ConfigurationApplicationSettingMapper INSTANCE =
            Mappers.getMapper(ConfigurationApplicationSettingMapper.class);

    @Mapping(target = "settingName", source = "name")
    @Mapping(target = "settingType", source = "type")
    @Mapping(target = "settingValue", source = "value")
    @Mapping(target = "readOnly", source = "readonly")
    ConfigurationApplicationSettingResponse toResponse(ConfigurationApplicationSetting setting);
}
