package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DetailedInfo {
    @JsonIgnore
    private long id;          // соответствует _id, игнорируется при JSON
    private long ts;
    private Device device;
    private Wifi wifi;
    private Gps gps;
    private Mobile mobile;
    private Mobile mobile2;   // для второй SIM

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Device {
        private Integer batteryLevel;
        private String batteryCharging;
        private Boolean wifi;
        private Boolean gps;
        private String ip;
        private Boolean keyguard;
        private Integer ringVolume;
        private Boolean mobileData;
        private Boolean bluetooth;
        private Boolean usbStorage;
        private Integer memoryTotal;
        private Integer memoryAvailable;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Wifi {
        private Integer rssi;
        private String ssid;
        private String security;
        private String state;
        private String ip;
        private Long tx;
        private Long rx;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Gps {
        private String state;
        private String provider;
        private Double lat;
        private Double lon;
        private Double alt;
        private Double speed;
        private Double course;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Mobile {
        private Integer rssi;
        private String carrier;
        private String number;
        private String imsi;
        private Boolean data;
        private String ip;
        private String state;
        private String simState;
        private Long tx;
        private Long rx;
    }
}
