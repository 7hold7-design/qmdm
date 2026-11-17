package com.qmdm.dto;

import lombok.Data;

@Data
public class ApplicationAttachmentRequest {
    private String configurationId;
    private String action;      // "install" | "remove" | "none"
    private Boolean showIcon;
    /** null = auto-latest под arch устройства; иначе — жёстко закреплённая версия */
    private Long versionId;
}
