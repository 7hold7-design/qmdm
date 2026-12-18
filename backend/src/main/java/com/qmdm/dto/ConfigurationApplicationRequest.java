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
    /**
     * Запуск после установки. {@code null} — «не задано» (устройство получает значение каталога).
     */
    private Boolean runAfterInstall;
    /**
     * Запуск при загрузке. {@code null} — «не задано» (устройство получает значение каталога).
     */
    private Boolean runAtBoot;
    /**
     * Своё название ярлыка. {@code null}/пусто — системное название приложения.
     */
    private String iconText;
    /**
     * Своя картинка ярлыка (только http/https). {@code null}/пусто — системная иконка приложения.
     */
    private String iconUrl;
    /**
     * Скрыть приложение на устройстве под Device Owner ({@code setApplicationHidden}).
     * {@code null}/false — не скрывать. Единственный способ убрать системные приложения
     * (V57, см. {@code configuration_applications.hidden}).
     */
    private Boolean hidden;
    /** null = auto-latest под arch устройства; иначе — жёстко закреплённая версия */
    private Long versionId;
}
