package com.qmdm.dto;

import lombok.Data;

@Data
public class ConfigurationApplicationRequest {
    private String applicationId;
    private Boolean remove;
    private Boolean showIcon;
    private Integer sortOrder;
    private Integer keycode;
    private Boolean bottom;
    private Boolean longtap;
    /** null = auto-latest под arch устройства; иначе — жёстко закреплённая версия */
    private Long versionId;
}
