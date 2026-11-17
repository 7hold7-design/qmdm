package com.qmdm.dto;

import com.qmdm.mapper.CommandMapper;
import com.qmdm.model.Command;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.Map;

@Data
public class CommandDTO {
    private String id;
    private String deviceId;
    private Command.CommandType type;
    private Map<String, Object> parameters;
    private Command.CommandStatus status;
    private Map<String, Object> result;
    private String errorMessage;
    private LocalDateTime sentAt;
    private LocalDateTime completedAt;
    private LocalDateTime createdAt;

    /**
     * Обратная совместимость: делегирует в {@link CommandMapper} (MapStruct).
     */
    public static CommandDTO fromEntity(Command command) {
        return CommandMapper.INSTANCE.toDto(command);
    }
}
