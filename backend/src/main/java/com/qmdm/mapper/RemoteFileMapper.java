package com.qmdm.mapper;

import com.qmdm.dto.hmdm.RemoteFile;
import com.qmdm.model.ConfigurationFile;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ConfigurationFile} → {@link RemoteFile} (контур устройства).
 *
 * <p>{@code path} ← {@code devicePath}; {@code url} ← {@code externalUrl}, а при его
 * отсутствии — {@code filePath} (та же логика, что в прежнем ручном коде).
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface RemoteFileMapper {

    RemoteFileMapper INSTANCE = Mappers.getMapper(RemoteFileMapper.class);

    @Mapping(target = "path", source = "devicePath")
    @Mapping(target = "url",
            expression = "java(file.getExternalUrl() != null ? file.getExternalUrl() : file.getFilePath())")
    RemoteFile toDto(ConfigurationFile file);
}
