package com.qmdm.mapper;

import com.qmdm.dto.ConfigurationFileResponse;
import com.qmdm.model.ConfigurationFile;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ConfigurationFile} → {@link ConfigurationFileResponse}.
 *
 * <p>Все поля совпадают по имени ({@code id}, {@code devicePath}, {@code filePath},
 * {@code externalUrl}, {@code remove}, {@code checksum}, {@code lastUpdate}).
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ConfigurationFileMapper {

    ConfigurationFileMapper INSTANCE = Mappers.getMapper(ConfigurationFileMapper.class);

    ConfigurationFileResponse toResponse(ConfigurationFile file);
}
