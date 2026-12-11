package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.LinkedList;
import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DeviceInfo {
    private String model;
    private String manufacturer;
    private Integer apiLevel;
    private List<Integer> permissions = new LinkedList<>();
    private List<Application> applications = new LinkedList<>();
    private List<RemoteFile> files = new LinkedList<>();
    private String deviceId;
    private String phone;
    private String imei;
    private Boolean mdmMode;
    private Boolean kioskMode;
    private Integer batteryLevel;
    private String batteryCharging;
    private String androidVersion;
    private Boolean factoryReset;
    private Location location;
    private String launcherType;
    private String launcherPackage;
    private Boolean defaultLauncher;
    private String iccid;
    private String imsi;
    private String phone2;
    private String imei2;
    private String iccid2;
    private String imsi2;
    private String cpu;
    private String serial;
    private String custom1;
    private String custom2;
    private String custom3;

    /** Фактические значения «Настроек приложений» на устройстве (обратная запись, техдолг №45). */
    private List<ApplicationSetting> applicationSettings = new LinkedList<>();

    /**
     * Провенанс сборки клиента: короткий git-commit, из которого собран APK на устройстве.
     * Позволяет найти исходный код релиза (вместе с {@code mapping.txt}) без доступа к устройству.
     * Недоверенный ввод — перед сохранением нормализуется ({@code DeviceService.processDeviceInfo}).
     */
    private String gitCommit;

    @Data
    public static class Location {
        private Long ts;
        private Double lat;
        private Double lon;
    }
}
