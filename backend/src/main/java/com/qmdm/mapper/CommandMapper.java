package com.qmdm.mapper;

import com.qmdm.dto.CommandDTO;
import com.qmdm.model.Command;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link Command} → {@link CommandDTO}.
 *
 * <p>Поля сопоставляются по имени (id, deviceId, type, parameters, status, result,
 * errorMessage, sentAt, completedAt, createdAt). Служебные поля сущности
 * ({@code expiresAt}, {@code retryCount}) в DTO не отдаются.
 */
@Mapper(componentModel = "default")
public interface CommandMapper {

    CommandMapper INSTANCE = Mappers.getMapper(CommandMapper.class);

    CommandDTO toDto(Command command);
}
