package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Последнее известное положение устройства относительно геозоны.
 *
 * <p><b>Зачем.</b> Координаты приходят периодически, и без сохранения состояния
 * каждое измерение внутри зоны давало бы новое оповещение. Оповещение создаётся
 * только на <b>переход</b> границы (снаружи → внутрь и наоборот), для чего нужно
 * помнить предыдущее значение.
 *
 * <p>Запись уникальна по паре {@code (geofenceId, deviceId)}.
 */
@Entity
@Table(name = "geofence_device_state",
       uniqueConstraints = @UniqueConstraint(name = "ux_geofence_device_state",
               columnNames = {"geofence_id", "device_id"}))
@Data
@NoArgsConstructor
public class GeofenceDeviceState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "geofence_id", nullable = false, length = 255)
    private String geofenceId;

    /** {@code devices.device_id} (не UUID). */
    @Column(name = "device_id", nullable = false, length = 255)
    private String deviceId;

    @Column(name = "inside", nullable = false)
    private Boolean inside;

    /** Время точки на устройстве (epoch millis) — диагностика «насколько свежи данные». */
    @Column(name = "last_ts")
    private Long lastTs;

    /**
     * Сколько подряд идущих точек подтверждают текущую сторону ({@link #inside}).
     *
     * <p><b>Зачем.</b> Алерт создаётся на «сыром» переходе (одна точка) — этого достаточно
     * для уведомления. Но действие (смена конфигурации, блокировка) по одной шумной точке
     * на границе зоны могло бы сработать из-за дрейфа GPS. Поэтому для зон С ДЕЙСТВИЯМИ
     * переход считается подтверждённым только после N точек подряд на новой стороне.
     */
    @Column(name = "pending_inside_count", nullable = false)
    private Integer pendingInsideCount = 0;

    /** Когда последний раз применялось действие по этой зоне (cooldown от повторов). */
    @Column(name = "last_action_at")
    private LocalDateTime lastActionAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
