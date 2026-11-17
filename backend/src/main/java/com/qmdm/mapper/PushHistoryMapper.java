package com.qmdm.mapper;

import com.qmdm.dto.push.PushHistoryDto;
import com.qmdm.model.PushHistory;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link PushHistory} → {@link PushHistoryDto}.
 *
 * <p>Поля сопоставляются по имени (id, deviceId, pushType, payload, status,
 * errorMessage, createdAt, sentAt).
 */
@Mapper(componentModel = "default")
public interface PushHistoryMapper {

    PushHistoryMapper INSTANCE = Mappers.getMapper(PushHistoryMapper.class);

    PushHistoryDto toDto(PushHistory history);
}
