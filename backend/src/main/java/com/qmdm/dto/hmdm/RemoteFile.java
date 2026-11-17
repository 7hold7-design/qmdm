package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RemoteFile {
    private String path;
    private String url;
    private String checksum;
    private Boolean remove;
    private Long lastUpdate;
}
