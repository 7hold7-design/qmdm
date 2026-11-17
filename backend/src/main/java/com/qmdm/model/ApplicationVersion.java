package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "application_versions", indexes = {
        @Index(name = "idx_app_ver_app_arch_created",
                columnList = "application_id, arch_type, created_at"),
        @Index(name = "idx_app_ver_deprecated",
                columnList = "application_id, is_deprecated")
})
@Data
@NoArgsConstructor
public class ApplicationVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(length = 50)
    private String version;

    @Column(name = "version_code")
    private Integer versionCode;

    @Column(columnDefinition = "TEXT")
    private String url;

    @Column(name = "arch_type", nullable = false, length = 32)
    private String archType = "universal";

    @Column(length = 128)
    private String checksum;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "is_deprecated", nullable = false)
    private Boolean deprecated = false;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
