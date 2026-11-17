package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "logging_rules")
@Data
@NoArgsConstructor
public class LoggingRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "configuration_id", nullable = false)
    private Configuration configuration;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false)
    private Boolean active = true;

    /** 5=VERBOSE, 4=DEBUG, 3=INFO, 2=WARN, 1=ERROR */
    @Column(name = "log_level", nullable = false)
    private Integer logLevel = 3;

    @Column(columnDefinition = "TEXT")
    private String filter;

    @Column(name = "package_id", length = 255)
    private String packageId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
