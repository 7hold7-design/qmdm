package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "device_groups")
@Data
@NoArgsConstructor
public class Group {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    /**
     * Название узла. Уникальность — <b>в пределах родителя</b> (индекс
     * {@code ux_device_groups_parent_name} из V37), поэтому {@code unique = true} здесь не ставим:
     * DDL генерирует Flyway, а аннотация только вводила бы в заблуждение.
     */
    @Column(nullable = false)
    private String name;

    @Column(length = 1000)
    private String description;

    private String color; // HEX, для UI

    /**
     * Родитель в дереве (компания/проект). {@code null} — корень.
     *
     * <p>Хранится плоской строкой (а не {@code @ManyToOne}): дерево не даёт ленивых коллекций,
     * зато исключает циклы и {@code LazyInitializationException} (см. {@code GroupTreePolicy}).
     */
    @Column(name = "parent_id")
    private String parentId;

    /**
     * Конфигурация по умолчанию для устройств, разворачиваемых в этот узел
     * (enrollment по {@code groups}); {@code null} — не задана.
     */
    @Column(name = "default_configuration_id")
    private String defaultConfigurationId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
