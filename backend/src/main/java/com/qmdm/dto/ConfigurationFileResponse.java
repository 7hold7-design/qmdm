package com.qmdm.dto;

import lombok.Data;

@Data
public class ConfigurationFileResponse {
    private Long id;
    private String devicePath;
    private String filePath;
    private String externalUrl;
    private Boolean remove;
    private String checksum;
    private Long lastUpdate;
}
