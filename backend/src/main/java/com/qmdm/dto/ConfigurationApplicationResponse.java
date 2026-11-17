package com.qmdm.dto;

import lombok.Data;

@Data
public class ConfigurationApplicationResponse {
    private String configurationId;
    private String configurationName;
    private String action; // "install" или "remove"
    private Boolean showIcon;
    private Long applicationVersionId;
    private String applicationVersionName;
}
