package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Назначение профиля на цель: узел дерева групп ({@link Scope#GROUP}) или устройство
 * ({@link Scope#DEVICE}).
 *
 * <p>Приоритеты (реализация — {@code EffectiveSettingsResolver}): профиль на устройстве
 * сильнее группового; среди групповых сильнее тот, чей узел <b>глубже</b>; внутри одного
 * уровня — поле {@code priority} (меньше = сильнее, задаётся порядком в панели).
 */
@Entity
@Table(name = "device_profile_assignments")
@Data
@NoArgsConstructor
public class DeviceProfileAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "profile_id", nullable = false, length = 255)
    private String profileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 16)
    private Scope scope;

    /** {@code Group#getId()} при {@link Scope#GROUP} либо {@code Device#getDeviceId()} при {@link Scope#DEVICE}. */
    @Column(name = "target_id", nullable = false, length = 255)
    private String targetId;

    /**
     * Порядок применения внутри одного уровня: <b>меньше = сильнее</b>. Значение по умолчанию
     * (100) — «в конец списка»: если приоритеты не задавались, поведение предсказуемо.
     */
    @Column(name = "priority", nullable = false)
    private Integer priority = 100;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public enum Scope {
        /** Профиль назначен на узел дерева групп: применяется к устройствам узла и всего поддерева. */
        GROUP,
        /** Профиль назначен на конкретное устройство: высший приоритет. */
        DEVICE
    }

    public DeviceProfileAssignment(String profileId, Scope scope, String targetId, Integer priority) {
        this.profileId = profileId;
        this.scope = scope;
        this.targetId = targetId;
        this.priority = priority;
    }
}
