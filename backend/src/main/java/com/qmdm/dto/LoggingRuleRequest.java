package com.qmdm.dto;

import lombok.Data;

@Data
public class LoggingRuleRequest {
    private Long id;
    private String name;
    private Boolean active;
    private Integer logLevel;
    private String filter;
    private String packageId;
}
