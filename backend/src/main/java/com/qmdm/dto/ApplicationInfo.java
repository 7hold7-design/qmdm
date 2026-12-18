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
    private Boolean runAtBoot;
    /**
     * Своё название ярлыка (per-config). {@code null} — системное название приложения.
     */
    private String iconText;
    /**
     * Своя картинка ярлыка (per-config, http/https). {@code null} — системная иконка приложения.
     */
    private String iconUrl;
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
    /**
     * Скрыть приложение на устройстве под Device Owner ({@code setApplicationHidden}, V57).
     * {@code null}/false — не скрывать.
     */
    private Boolean hidden;
}
