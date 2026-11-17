package com.qmdm.mapper;

import com.qmdm.dto.DeviceDTO;
import com.qmdm.model.Device;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link Device} → {@link DeviceDTO}.
 *
 * <p>Компонентная модель {@code default}: маппер — чистый преобразователь,
 * вызывается статически ({@link #INSTANCE}). Так сохраняются существующие
 * call-sites и тесты на {@code @InjectMocks} (без изменения конструкторов сервисов).
 */
@Mapper(componentModel = "default")
public interface DeviceMapper {

    DeviceMapper INSTANCE = Mappers.getMapper(DeviceMapper.class);

    /**
     * {@code locked} — {@code Boolean} в сущности (возможен {@code null} до записи),
     * в DTO всегда нормализуем к {@code true}/{@code false} (поведение как в прежнем ручном коде).
     */
    @Mapping(target = "locked", expression = "java(Boolean.TRUE.equals(device.getLocked()))")
    DeviceDTO toDto(Device device);
}
