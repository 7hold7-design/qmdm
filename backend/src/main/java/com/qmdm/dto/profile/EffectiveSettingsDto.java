package com.qmdm.dto.profile;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Эффективные настройки устройства: что именно уедет на устройство и откуда взято. */
@Data
public class EffectiveSettingsDto {

    private String deviceId;
    private String deviceName;
    private String configurationId;
    private String configurationName;

    /** Применимые профили в порядке применения (сильнейший — первым). */
    private List<ProfileAssignmentDto> profiles = new ArrayList<>();

    /** Значения всех разрешённых полей: конфигурация + переопределения профилей. */
    private List<EffectiveSettingDto> settings = new ArrayList<>();
}
