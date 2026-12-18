package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Оповещение MDM (журнал алёртов).
 *
 * <p>Первая реализация — оповещения геозон ({@link #TYPE_GEOFENCE_ENTER} /
 * {@link #TYPE_GEOFENCE_EXIT}). Тип вынесен в строку, чтобы добавлять новые
 * источники оповещений (политики соответствия, батарея и т.п.) без изменения схемы.
 *
 * <p><b>Секретов не содержит</b> ({@code 04-security-mdm.md} §7): только координаты,
 * имя зоны и идентификатор устройства. Логин подтвердившего администратора пишется
 * без пароля/токена.
 */
@Entity
@Table(name = "alerts")
@Data
@NoArgsConstructor
public class Alert {

    /** Устройство вошло в зону. */
    public static final String TYPE_GEOFENCE_ENTER = "GEOFENCE_ENTER";

    /** Устройство вышло из зоны. */
    public static final String TYPE_GEOFENCE_EXIT = "GEOFENCE_EXIT";

    /** Изменилась настройка приложения на устройстве (обратная запись, №45.3). */
    public static final String TYPE_APP_SETTING_CHANGED = "APP_SETTING_CHANGED";

    /** Уровни важности (для UI-фильтра). */
    public static final String SEVERITY_INFO = "INFO";
    public static final String SEVERITY_WARNING = "WARNING";
    public static final String SEVERITY_CRITICAL = "CRITICAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String type;

    @Column(nullable = false, length = 16)
    private String severity = SEVERITY_WARNING;

    @Column(name = "geofence_id")
    private String geofenceId;

    /** Имя зоны на момент события (денормализация: зону могут переименовать/удалить). */
    @Column(name = "geofence_name", length = 255)
    private String geofenceName;

    /** {@code devices.device_id} (не UUID). */
    @Column(name = "device_id", nullable = false, length = 255)
    private String deviceId;

    @Column(length = 512)
    private String message;

    @Column(name = "lat")
    private Double lat;

    @Column(name = "lon")
    private Double lon;

    /** Время точки на устройстве (epoch millis). */
    @Column(name = "ts")
    private Long ts;

    @Column(nullable = false)
    private Boolean acknowledged = false;

    @Column(name = "acknowledged_at")
    private LocalDateTime acknowledgedAt;

    /** Логин администратора (пароль/токен не пишутся). */
    @Column(name = "acknowledged_by", length = 128)
    private String acknowledgedBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
