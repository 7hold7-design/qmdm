package com.qmdm.dto.push;

import lombok.Data;

@Data
public class AdminPushRequest {
    private String target;              // DEVICE | CONFIGURATION | GROUP | ALL
    private String deviceId;
    private String configurationId;
    private String groupId;
    private String messageType;         // configUpdated, runApp, …
    private String payload;             // JSON-строка или null
}
