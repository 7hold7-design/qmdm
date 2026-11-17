package com.qmdm.dto.settings;

import lombok.Data;

/**
 * Контракт панели: одна настройка ({@code key}/{@code value}).
 *
 * <p>Плоская пара — так фронтенд читает и пишет настройки одним и тем же объектом.
 */
@Data
public class AppSettingDto {

    private String key;
    private String value;
    private String description;
}
