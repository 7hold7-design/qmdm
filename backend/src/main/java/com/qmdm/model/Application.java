package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.util.List;
import java.util.ArrayList;
import java.time.LocalDateTime;

@Entity
@Table(name = "applications")
@Data
public class Application {
    @Id
    @Column(name = "id", length = 255)
    private String id;   // UUID в виде строки
    
//   @Column(name = "numeric_id", nullable = false)
//   private Long numericId;

    @Column(name = "package_name", nullable = false)
    private String pkg;

    @Column(nullable = false)
    private String name;

    @Column(name = "version")
    private String version;

    @Column(name = "version_code")
    private Integer versionCode;

    @Column(name = "apk_url")
    private String apkUrl;

    @Column(name = "icon_url")
    private String iconUrl;

    @Column(name = "system_app")
    private Boolean systemApp = false;

    @Column(name = "show_icon")
    private Boolean showIcon = true;

    @Column(name = "customer_id")
    private Integer customerId;

    @Column(name = "run_after_install")
    private Boolean runAfterInstall = false;

    @OneToOne
    @JoinColumn(name = "latest_version")
    private ApplicationVersion latestVersion;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

   @Column(name = "run_at_boot")
   private Boolean runAtBoot = false;

   @Column(name = "arch_type")
   private String archType; // "universal", "arm64", "armeabi"

   @Column(name = "signature_checksum")
   private String signatureChecksum; // Base64url-no-padding SHA-256 сертификата (для QR-кода)
   
  @OneToMany(mappedBy = "application", cascade = CascadeType.ALL, orphanRemoval = true)
private List<ConfigurationApplication> configurationApplications = new ArrayList<>();
}
