package com.qmdm.dto.bundle;

import lombok.Data;

/**
 * Элемент пакета приложений (ответ панели): приложение каталога с настройками,
 * переносимыми в строку конфигурации при применении пакета.
 *
 * <p>{@code packageName}/{@code appName} — денормализация из каталога, чтобы панель
 * показывала пакет без дополнительных запросов к каталогу.
 */
@Data
public class AppBundleItemDto {

    private String applicationId;
    private String packageName;
    private String appName;

    /** Версия: {@code null} — «авто (последняя под arch)». */
    private Long versionId;
    private String versionLabel;

    private Boolean remove;
    private Boolean showIcon;
    private Integer sortOrder;
    private Integer keycode;
    private Boolean bottom;
    private Boolean longtap;
    private Boolean hidden;
    private String iconText;
    private String iconUrl;
}
