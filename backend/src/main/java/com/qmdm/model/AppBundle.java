package com.qmdm.model;

import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Пакет приложений (Application Bundle) — именованный набор приложений каталога,
 * применяемый к конфигурациям одним действием.
 *
 * <p>Пакет — «шаблон состава»: при применении его элементы разворачиваются в обычные
 * строки {@link ConfigurationApplication}. Контур устройства ({@code /rest/**}) не
 * затрагивается — клиент получает приложения как раньше.
 *
 * <p>{@code equals}/{@code hashCode} — по идентификатору, а не по всем полям
 * (правила {@code 02-server-backend.md} §6a.2.3): сущность со связями в {@code Set}
 * с {@code @Data} по всем полям даёт циклический {@code hashCode}.
 */
@Entity
@Table(name = "app_bundles")
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class AppBundle {

    @Id
    @Column(name = "id", length = 255)
    @EqualsAndHashCode.Include
    private String id;   // UUID в виде строки

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "description", length = 1000)
    private String description;

    @Column(name = "created_by", length = 255)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Элементы состава. Каскадное удаление пакета удаляет и элементы (в схеме дублируется
     * {@code ON DELETE CASCADE}). {@code orphanRemoval} убирает элементы, исключённые из списка.
     */
    @OneToMany(mappedBy = "bundle", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AppBundleItem> items = new ArrayList<>();
}
