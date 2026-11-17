package com.qmdm.mapper;

import com.qmdm.dto.hmdm.ApplicationSetting;
import com.qmdm.model.ConfigurationApplicationSetting;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ConfigurationApplicationSetting} → {@link ApplicationSetting} (контур устройства).
 *
 * <p>Преобразования типов и дефолты сохранены как в прежнем ручном коде:
 * {@code type} ({@code Integer}) → {@code int} ({@code null} → {@code 0});
 * {@code readonly} ({@code Boolean}) → {@code readOnly} ({@code boolean}, {@code null} → {@code false});
 * {@code lastUpdate} ({@code Long}) → {@code long} (при {@code null} — текущее время сервера).
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ApplicationSettingMapper {

    ApplicationSettingMapper INSTANCE = Mappers.getMapper(ApplicationSettingMapper.class);

    @Mapping(target = "type",
            expression = "java(com.qmdm.mapper.MapperSupport.intOrZero(setting.getType()))")
    @Mapping(target = "readOnly", source = "readonly")
    @Mapping(target = "lastUpdate",
            expression = "java(setting.getLastUpdate() != null ? setting.getLastUpdate() : System.currentTimeMillis())")
    ApplicationSetting toDto(ConfigurationApplicationSetting setting);
}
