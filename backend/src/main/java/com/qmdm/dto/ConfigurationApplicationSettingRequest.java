package com.qmdm.dto;

import lombok.Data;

@Data
public class ConfigurationApplicationSettingRequest {
    private String packageId;
    private String settingName;
    private Integer settingType;
    private String settingValue;
    private Boolean readOnly;
    private Long lastUpdate;
}
