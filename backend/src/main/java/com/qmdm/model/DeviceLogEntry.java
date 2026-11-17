package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

@Entity
@Table(name = "device_log")
@Data
public class DeviceLogEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_number", nullable = false, length = 128)
    private String deviceNumber;

    @Column(name = "device_id", length = 128)
    private String deviceId;

    @Column(name = "timestamp", nullable = false)
    private Long timestamp;

    @Column(name = "log_level", nullable = false)
    private Integer logLevel;

    @Column(name = "package_id", length = 255)
    private String packageId;

    // ВАЖНО: без @Lob, иначе Hibernate в PostgreSQL ждёт тип oid
    @Column(name = "message", columnDefinition = "TEXT")
    private String message;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;
}
