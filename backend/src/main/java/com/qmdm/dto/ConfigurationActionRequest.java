package com.qmdm.dto;

import lombok.Data;

@Data
public class ConfigurationActionRequest {
    private String action;
    private String categories;
    private String packageId;
    private String activity;
    private String schemes;
    private String hosts;
    private String mimeTypes;
}
