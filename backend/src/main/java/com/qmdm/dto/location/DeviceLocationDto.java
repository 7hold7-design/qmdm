package com.qmdm.dto.location;

import com.qmdm.model.DeviceLocation;
import lombok.Data;

import java.time.OffsetDateTime;

/** Контракт панели: точка геолокации устройства. */
@Data
public class DeviceLocationDto {
    private Long id;
    private String deviceId;
    private Double lat;
    private Double lon;
    private Long ts;
    private OffsetDateTime receivedAt;

    public static DeviceLocationDto fromEntity(DeviceLocation e) {
        DeviceLocationDto d = new DeviceLocationDto();
        d.setId(e.getId());
        d.setDeviceId(e.getDeviceId());
        d.setLat(e.getLat());
        d.setLon(e.getLon());
        d.setTs(e.getTs());
        d.setReceivedAt(e.getReceivedAt());
        return d;
    }
}
