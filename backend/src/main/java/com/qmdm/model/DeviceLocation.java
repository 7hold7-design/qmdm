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

    /**
     * Радиус неточности фикса, метры ({@code null} — устройство не сообщило или значение
     * отброшено как недостоверное).
     *
     * <p>Это <b>часть измерения</b>: по точности видно, «шум» это или реальное перемещение,
     * и движок привязки к дорогам берёт её как радиус поиска дороги. Значение приходит из
     * публичного контура, поэтому санитизируется в {@code LocationService}.
     */
    @Column(name = "accuracy")
    private Double accuracy;

    /** Скорость по данным провайдера, м/с ({@code null} — неизвестна). */
    @Column(name = "speed")
    private Double speed;

    /** Курс, градусы 0..360 ({@code null} — неизвестен). */
    @Column(name = "bearing")
    private Double bearing;

    @CreationTimestamp
    @Column(name = "received_at", updatable = false)
    private OffsetDateTime receivedAt;
}
