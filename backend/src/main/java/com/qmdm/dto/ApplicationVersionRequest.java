package com.qmdm.dto;

import lombok.Data;

@Data
public class ApplicationVersionRequest {
    private String version;
    private Integer versionCode;
    private String url;
    private String archType;   // universal | arm64 | armeabi | x86 | x86_64
    private String checksum;
    private Long fileSize;
    private Boolean deprecated;
}
