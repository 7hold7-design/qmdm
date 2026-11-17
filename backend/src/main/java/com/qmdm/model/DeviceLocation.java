package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;

/**
 * Точка геолокации, выгруженная Android-клиентом.
 *
 * <p>Данные от устройства недоверенные: координаты и время валидируются
 * в {@code LocationService} перед сохранением (см. {@code 04-security-mdm.md} §2).
 * Время точки ({@code ts}) — epoch millis на устройстве, поэтому хранится как {@code BIGINT};
 * для ретеншена используется {@code receivedAt} (время приёма сервером).
 */
@Entity
@Table(name = "device_locations")
@Data
@NoArgsConstructor
public class DeviceLocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false, length = 128)
    private String deviceId;

    @Column(name = "lat", nullable = false)
    private Double lat;

    @Column(name = "lon", nullable = false)
    private Double lon;

    @Column(name = "ts", nullable = false)
    private Long ts;

    @CreationTimestamp
    @Column(name = "received_at", updatable = false)
    private OffsetDateTime receivedAt;
}
