package com.qmdm.dto.push;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PushHistoryFilter {
    private String deviceId;
    private String pushType;
    private String payload;
    private String status;
    private LocalDateTime dateFrom;
    private LocalDateTime dateTo;
}
