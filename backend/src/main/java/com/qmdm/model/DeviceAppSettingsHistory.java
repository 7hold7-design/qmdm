package com.qmdm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Журнал изменений «Настроек приложений» (техдолг №45.3, срез 3) — <b>append-only</b>.
 *
 * <p>Строка создаётся <b>только при изменении</b> значения на устройстве (или его появлении/
 * исчезновении): снимок приходит в {@code POST /rest/public/sync/info} (R3), сервер сравнивает его
 * с предыдущим снимком ({@code devices.info}) — см. {@code DeviceService.processDeviceInfo} и
 * {@code service/deviceinfo/AppSettingsHistoryPolicy}.
 *
 * <p><b>Колонки объявлены явно</b> (правило {@code 02-server-backend.md} §6a.2.8): неявный вывод
 * имён — источник дефекта {@code missing column} при {@code ddl-auto: validate}. Для {@code TEXT}
 * используется {@code columnDefinition = "TEXT"} (без {@code @Lob} — иначе Hibernate ждёт {@code oid}).
 */
@Entity
@Table(name = "device_app_settings_history")
@Data
@NoArgsConstructor
public class DeviceAppSettingsHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    /** Номер устройства ({@code devices.device_id}) — ссылка строкой, без FK (как в {@code device_log}). */
    @Column(name = "device_number", nullable = false, length = 128)
    private String deviceNumber;

    /** UUID устройства ({@code devices.id}), резолвится на сервере (для ссылки из панели). */
    @Column(name = "device_id", length = 255)
    private String deviceId;

    @Column(name = "package_id", nullable = false, length = 255)
    private String packageId;

    @Column(name = "setting_name", nullable = false, length = 255)
    private String name;

    /** Санитизированное значение; {@code null} для {@code change_type = 'REMOVED'}. */
    @Column(name = "setting_value", columnDefinition = "TEXT")
    private String value;

    /** {@code FIRST_SEEN} | {@code CHANGED} | {@code REMOVED}. */
    @Column(name = "change_type", nullable = false, length = 16)
    private String changeType;

    @Column(name = "reported_at")
    private Long reportedAt;

    /** «Стенное» время сервера (без зоны) — момент обнаружения изменения. */
    @Column(name = "detected_at", nullable = false)
    private LocalDateTime detectedAt;
}
