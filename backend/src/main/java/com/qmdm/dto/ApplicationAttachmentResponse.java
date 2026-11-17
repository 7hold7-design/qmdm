package com.qmdm.dto;

import lombok.Data;

@Data
public class ApplicationAttachmentResponse {
    private String configurationId;
    private String configurationName;
    private Boolean remove;
    private Boolean showIcon;
    private Long applicationVersionId; // если используется
}
