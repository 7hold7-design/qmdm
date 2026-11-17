package com.qmdm.dto.log;

import com.qmdm.model.DeviceLogEntry;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DeviceLogEntryDto {
    private Long id;
    private String deviceNumber;
    private String deviceId;
    private Long timestamp;
    private Integer logLevel;
    private String levelName;
    private String packageId;
    private String message;
    private LocalDateTime receivedAt;

    public static DeviceLogEntryDto from(DeviceLogEntry e) {
        DeviceLogEntryDto d = new DeviceLogEntryDto();
        d.setId(e.getId());
        d.setDeviceNumber(e.getDeviceNumber());
        d.setDeviceId(e.getDeviceId());
        d.setTimestamp(e.getTimestamp());
        d.setLogLevel(e.getLogLevel());
        d.setLevelName(levelName(e.getLogLevel()));
        d.setPackageId(e.getPackageId());
        d.setMessage(e.getMessage());
        d.setReceivedAt(e.getReceivedAt());
        return d;
    }

    public static String levelName(Integer level) {
        if (level == null) return "UNKNOWN";
        return switch (level) {
            case 5 -> "VERBOSE";
            case 4 -> "DEBUG";
            case 3 -> "INFO";
            case 2 -> "WARN";
            case 1 -> "ERROR";
            default -> "L" + level;
        };
    }
}
