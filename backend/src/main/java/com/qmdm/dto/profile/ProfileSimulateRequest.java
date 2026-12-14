package com.qmdm.dto.profile;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Запрос «симулятора результата» (PS1): что получат устройства, если назначить эти профили. */
@Data
public class ProfileSimulateRequest {

    /** Конфигурация, относительно которой считается результат (необязательно). */
    private String configurationId;

    /** Профили в порядке применения (первый — сильнейший). */
    private List<String> profileIds = new ArrayList<>();
}
