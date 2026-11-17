package com.qmdm.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class ApplicationInfo {
    private String id;
    private String packageName;
    private String name;
    private String version;
    private Integer versionCode;
    private Boolean systemApp;
    @JsonProperty("showIcon")
    private Boolean showIcon;
    private Boolean runAfterInstall;
    private String pkg;
    @JsonProperty("remove")
    private Boolean remove;
    @JsonProperty("sortOrder")
    private Integer sortOrder;
    private String action;
    private Integer keycode;
    private Boolean bottom;
    private Boolean longtap;
    /** null = auto-latest; иначе — pinned version id */
    private Long applicationVersionId;
}
