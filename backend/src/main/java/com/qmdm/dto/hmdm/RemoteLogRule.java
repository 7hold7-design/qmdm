package com.qmdm.dto.hmdm;

import lombok.Data;

@Data
public class RemoteLogRule {
    private String name;
    private Boolean enabled;
    private Integer logLevel;
    private String filter;
    private String packageId;
}
