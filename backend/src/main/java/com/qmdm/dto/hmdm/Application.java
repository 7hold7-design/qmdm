package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class Application {
    private String id;
    private String pkg;
    private String name;
    private String url;
    private String version;
    private String versionName;
    private Boolean system;
    private Boolean remove;
    /**
     * Скрыть приложение на устройстве под Device Owner ({@code setApplicationHidden}, V57).
     * {@code null}/false — не скрывать. Клиент применяет обратимо.
     */
    private Boolean hidden;
    private Integer code;
    private String type;
    private Boolean runAfterInstall;
    private Boolean runAtBoot;
    private Boolean showIcon;
    private Boolean useKiosk;
    private String icon;
    private Boolean skipVersion;
    private String iconText;
    private Integer screenOrder;
    private Integer keyCode;
    private String intent;
    private Boolean longTap;
    private Boolean bottom;

    // Информационные поля о выбранной версии (клиент может игнорировать)
    private String archType;
    private String checksum;
    private Long size;
}
