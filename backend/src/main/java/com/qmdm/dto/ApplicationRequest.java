package com.qmdm.dto;

import lombok.Data;

@Data
public class ApplicationRequest {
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
    private Boolean runAtBoot;
    private String archType;
    private String signatureChecksum;
}

