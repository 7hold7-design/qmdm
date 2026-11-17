package com.qmdm.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ApplicationVersionResponse {
    private Long id;
    private String applicationId;
    private String version;
    private Integer versionCode;
    private String url;
    private String archType;
    private String checksum;
    private Long fileSize;
    private Boolean deprecated;
    private LocalDateTime createdAt;
}
