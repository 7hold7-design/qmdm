package com.qmdm.dto.push;

import com.qmdm.mapper.PushHistoryMapper;
import com.qmdm.model.PushHistory;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PushHistoryDto {
    private Long id;
    private String deviceId;
    private String pushType;
    private String payload;
    private String status;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime sentAt;

    /**
     * Обратная совместимость: делегирует в {@link PushHistoryMapper} (MapStruct).
     * Используется как method-reference ({@code PushHistoryDto::from}).
     */
    public static PushHistoryDto from(PushHistory h) {
        return PushHistoryMapper.INSTANCE.toDto(h);
    }
}
