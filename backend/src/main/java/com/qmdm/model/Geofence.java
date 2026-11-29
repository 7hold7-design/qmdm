package com.qmdm.model;

import com.qmdm.dto.geofence.GeofenceAction;
import com.qmdm.dto.geofence.GeofencePoint;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Геозона (geo-fencing) — область и правило оповещения о её пересечении.
 *
 * <p>Поддерживаются два типа:
 * <ul>
 *   <li>{@link #KIND_CIRCLE} — центр ({@code centerLat}/{@code centerLon}) и радиус в метрах;</li>
 *   <li>{@link #KIND_POLYGON} — список вершин ({@code points}, JSONB), замкнутый автоматически.</li>
 * </ul>
 *
 * <p><b>Область применения:</b> {@code groupId} и {@code configurationId}. Если оба
 * {@code null} — зона действует на весь парк. Если заданы оба — устройство должно
 * удовлетворять обоим условиям.
 *
 * <p>Координаты и вершины вводит администратор, поэтому они недоверенные и валидируются
 * в {@code GeofenceService} ({@code 04-security-mdm.md} §2).
 */
@Entity
@Table(name = "geofences")
@Data
@NoArgsConstructor
public class Geofence {

    /** Зона-круг: центр + радиус. */
    public static final String KIND_CIRCLE = "CIRCLE";

    /** Зона-полигон: список вершин. */
    public static final String KIND_POLYGON = "POLYGON";

    /** Минимальный радиус зоны (м): мельче — шум GPS. */
    public static final int MIN_RADIUS_M = 10;

    /** Максимальный радиус зоны (м): защита от «зоны на полстраны». */
    public static final int MAX_RADIUS_M = 100_000;

    /** Минимум вершин полигона (треугольник). */
    public static final int MIN_POLYGON_POINTS = 3;

    /** Максимум вершин полигона (защита от DoS при проверке точки). */
    public static final int MAX_POLYGON_POINTS = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(length = 1000)
    private String description;

    /** {@link #KIND_CIRCLE} | {@link #KIND_POLYGON}. */
    @Column(nullable = false, length = 16)
    private String kind;

    @Column(name = "center_lat")
    private Double centerLat;

    @Column(name = "center_lon")
    private Double centerLon;

    @Column(name = "radius_m")
    private Integer radiusM;

    /** Вершины полигона (JSONB). Для {@link #KIND_CIRCLE} — {@code null}. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<GeofencePoint> points;

    @Column(name = "group_id")
    private String groupId;

    @Column(name = "configuration_id")
    private String configurationId;

    @Column(nullable = false)
    private Boolean enabled = true;

    /**
     * Действия, применяемые при входе/выходе (JSONB-массив). Пустой список = «только оповещение»
     * (поведение прежних зон, обратная совместимость).
     *
     * <p>Хранится как JSONB по образцу {@link #points} — без отдельной таблицы: действий мало
     * (≤ 10), они всегда читаются вместе с зоной и не требуют запросов/join'ов.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<GeofenceAction> actions = new ArrayList<>();

    /**
     * Разрешены ли в зоне <b>опасные</b> действия (wipe/reboot/lock/reset/clear-data).
     *
     * <p>По умолчанию {@code false}: безопасный дефолт ({@code 04-security-mdm.md} §3.2 —
     * опасные операции не выполняются «сами собой»). Признак — часть явно сохранённой
     * администратором политики; менять его может только {@code ROLE_ADMIN}.
     */
    @Column(name = "allow_dangerous_actions", nullable = false)
    private Boolean allowDangerousActions = false;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
