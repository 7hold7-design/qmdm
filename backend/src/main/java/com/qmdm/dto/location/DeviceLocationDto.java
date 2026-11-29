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

    /**
     * Радиус неточности фикса, метры ({@code null} — неизвестен: старое устройство или
     * отсутствие метаданных). Панель рисует круг точности и подписывает «± м».
     */
    private Double accuracy;

    /** Скорость по данным провайдера, м/с ({@code null} — неизвестна). */
    private Double speed;

    /** Курс, градусы 0..360 ({@code null} — неизвестен). */
    private Double bearing;

    private OffsetDateTime receivedAt;

    public static DeviceLocationDto fromEntity(DeviceLocation e) {
        DeviceLocationDto d = new DeviceLocationDto();
        d.setId(e.getId());
        d.setDeviceId(e.getDeviceId());
        d.setLat(e.getLat());
        d.setLon(e.getLon());
        d.setTs(e.getTs());
        d.setAccuracy(e.getAccuracy());
        d.setSpeed(e.getSpeed());
        d.setBearing(e.getBearing());
        d.setReceivedAt(e.getReceivedAt());
        return d;
    }
}
