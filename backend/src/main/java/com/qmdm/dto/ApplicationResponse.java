package com.qmdm.dto;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class ApplicationResponse {
    private String id;
    private String packageName;
    private String name;
    private String version;
    private Integer versionCode;
    private String apkUrl;
    private String iconUrl;
    private Boolean systemApp;
    private Boolean showIcon;
    private Boolean runAfterInstall;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Boolean runAtBoot;
    private String archType;
    private String signatureChecksum;
}
