package com.qmdm.dto;

import lombok.Data;

@Data
public class DeviceRequest {
    private String deviceId;
    private String name;
    private String model;
    private String manufacturer;
    private String groupId;
    private String configurationId;
    private String groupName;
    private String configurationName;
    private String imei;
    private String serial;
    private String phone;
}
