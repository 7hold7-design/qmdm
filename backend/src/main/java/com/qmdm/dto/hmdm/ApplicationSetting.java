package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ApplicationSetting {
    private String packageId;
    private String name;
    private int type;
    private String value;
    private boolean readOnly;
    private long lastUpdate;
}
