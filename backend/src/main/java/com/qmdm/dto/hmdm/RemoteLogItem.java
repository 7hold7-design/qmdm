package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RemoteLogItem {
    @JsonIgnore
    private long id;          // соответствует _id в исходном коде (игнорируется при JSON)
    private long timestamp;
    private int logLevel;
    private String packageId;
    private String message;
}
