package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class Action {
    private String action;
    private String categories;
    private String packageId;
    private String activity;
    private String schemes;
    private String hosts;
    private String mimeTypes;
}
