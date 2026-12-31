package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Entity
@Table(name = "devices")
@Data
@NoArgsConstructor
public class Device {
    
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    
    @Column(unique = true, nullable = false)
    private String deviceId;
    
    @Column(nullable = false)
    private String name;
    
    @Column(nullable = false)
    private String model;
    
    @Column(nullable = false)
    private String manufacturer;
    
    @Column(name = "android_version")
    private String androidVersion;
    
    @Column(name = "api_level")
    private Integer apiLevel;
    
    @Enumerated(EnumType.STRING)
    private DeviceStatus status = DeviceStatus.PENDING;
    
    @Column(name = "last_seen")
    private LocalDateTime lastSeen;
    
    @Column(name = "enrollment_token")
    private String enrollmentToken;
    
    @Column(name = "enrolled_at")
    private LocalDateTime enrolledAt;
    
    @Column(name = "group_id")
    private String groupId;
    
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, String> properties = new HashMap<>();
    
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
    
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    
    @Version
    private Long version;
    
    public enum DeviceStatus {
        PENDING, ACTIVE, SUSPENDED, RETIRED
    }
    @Column(name = "configuration_id")
    private String configurationId;
    
   @JdbcTypeCode(SqlTypes.JSON)
   @Column(columnDefinition = "jsonb")
   private String info;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private String detailedInfo;

  @Column(nullable = false)
  private Boolean locked = false;

  /**
   * Причина блокировки, заданная администратором для конкретного устройства.
   * Имеет приоритет над {@code configurations.lock_message} (обратная совместимость).
   */
  @Column(name = "lock_message", length = 512)
  private String lockMessage;

  /**
   * Привязка устройства к ICCID (per-device SIM-блокировка, миграция V55): полный ICCID или
   * префикс (совпадение по «равно или начинается с»), несколько значений через запятую.
   * {@code null}/пусто — политика выключена. Отдаётся устройству в {@code ServerConfig.allowedIccid}
   * (контур {@code /rest/**}); при несовпадении с текущей SIM клиент блокирует экран.
   */
  @Column(name = "bound_iccid", length = 64)
  private String boundIccid;

  // ================= Режим «Потеряно» (Lost Mode, анти-кража, миграция V66) =================
  //
  // Per-device: пометка конкретного устройства как утерянного/украденного. Клиент блокирует
  // экран, показывает контакты для возврата и форсирует слежение. Состояние переживает ребут
  // и офлайн (клиент применяет его из ServerConfig; push lostModeChanged лишь ускоряет доставку).
  // Разбор решений -- memory-bank/adr-035-lost-mode.md.

  /** Включён ли режим «Потеряно». */
  @Column(name = "lost_mode", nullable = false)
  private Boolean lostMode = false;

  /** Сообщение на экране потери. {@code null} -- строка по умолчанию на клиенте. */
  @Column(name = "lost_message", length = 500)
  private String lostMessage;

  /** Телефон для возврата устройства. */
  @Column(name = "lost_contact_phone", length = 64)
  private String lostContactPhone;

  /** E-mail для возврата устройства. */
  @Column(name = "lost_contact_email", length = 255)
  private String lostContactEmail;

  /** Когда режим включён (аудит/панель). {@code null} -- не активен. */
  @Column(name = "lost_activated_at")
  private LocalDateTime lostActivatedAt;

  /** Логин администратора, включившего режим. {@code null} -- не активен. */
  @Column(name = "lost_activated_by", length = 255)
  private String lostActivatedBy;

  // ================= Результат оценки соответствия (B1.1, миграция V26) =================
  //
  // Денормализация: список устройств фильтруется/сортируется по статусу БЕЗ пересчёта
  // на каждый запрос. Значения обновляет ComplianceService (при приёме detailed info,
  // enrollment, смене конфигурации и ночным джобом).

  /** {@code OK} | {@code VIOLATION} | {@code UNKNOWN}; {@code null} — политика не применяется. */
  @Column(name = "compliance_status", length = 16)
  private String complianceStatus;

  /** Коды нарушений через запятую (например, {@code MIN_API_LEVEL,GPS_DISABLED}). */
  @Column(name = "compliance_violations", length = 512)
  private String complianceViolations;

  /** Когда выполнялась последняя оценка соответствия. */
  @Column(name = "compliance_checked_at")
  private LocalDateTime complianceCheckedAt;

  // ================= Отчёт о состоянии безопасности (G9, миграция V32) =================
  //
  // Результат отчёта устройства (/rest/devicesecurity/public/{number}). Денормализация:
  // compliance и карточка устройства читают статус без пересчёта. Секретов не содержит.

  /** Статус шифрования хранилища (ENCRYPTED/UNENCRYPTED/UNKNOWN/...). */
  @Column(name = "security_encryption_status", length = 32)
  private String securityEncryptionStatus;

  /** Активен ли always-on VPN на устройстве. */
  @Column(name = "security_vpn_active")
  private Boolean securityVpnActive;

  /** Пакет активного VPN (из отчёта). */
  @Column(name = "security_vpn_package", length = 255)
  private String securityVpnPackage;

  /** Сколько CA-сертификатов установлено на устройстве (из отчёта). */
  @Column(name = "security_ca_count")
  private Integer securityCaCount;

  /** Когда получен последний отчёт о состоянии безопасности. */
  @Column(name = "security_reported_at")
  private LocalDateTime securityReportedAt;

  /**
   * MAC фактически сопряжённых Bluetooth-устройств из отчёта (Bluetooth allowlist, V43), CSV.
   * Используется compliance ({@code BLUETOOTH_UNEXPECTED_DEVICE}): сравнение с allowlist
   * конфигурации. MAC — не секрет, но идентификатор периферии (в логи не выводить сверх нужного).
   */
  @Column(name = "security_bonded_bluetooth")
  private String securityBondedBluetooth;

  /**
   * Обнаружен ли root / незащищённая сборка ОС на устройстве (отчёт G9, миграция V45).
   * {@code null} — отчёта с этим полем ещё не было (старые APK): это не «не рутован».
   * Используется compliance-оценкой ({@code DEVICE_ROOTED}).
   */
  @Column(name = "security_rooted")
  private Boolean securityRooted;

  /**
   * Включён ли второй фактор (TOTP) на устройстве — информационно (отчёт G9, миграция V49).
   * {@code null} — устройство это поле не сообщало (старый APK): в панели «нет данных»,
   * а не «выключено». Секрет и коды на сервер не передаются (`plan-device-totp-status.md`).
   */
  @Column(name = "security_totp_enabled")
  private Boolean securityTotpEnabled;

  /**
   * Состояние accessibility-сервиса MDM на устройстве (отчёт G9, миграция V50): без него не работают
   * ни блокировка приложений вне списка, ни удалённый снимок экрана. {@code null} — не сообщено
   * (старый APK), а не «выключено» (`plan-monitoring-inactive.md`).
   */
  @Column(name = "security_accessibility_enabled")
  private Boolean securityAccessibilityEnabled;

  /**
   * Может ли устройство включить сервис само (выдано {@code WRITE_SECURE_SETTINGS}).
   * {@code false} — неустранимая слепая зона: включить сервис на устройстве нельзя.
   */
  @Column(name = "security_accessibility_can_enable")
  private Boolean securityAccessibilityCanEnable;

  // ================= Per-device ключ подписи /rest/** (ADR-030, миграция V63) =================
  //
  // Заменяет общий секрет HMAC-подписи контура устройств. Ключ генерируется при enrollment,
  // Клиент хранит его в Android Keystore и подписывает /rest/** только им; сервер выбирает
  // ключ по {number} из пути. Секрет на устройство уходит один раз (в ответе enrollment).
  // Логировать значения НЕЛЬЗЯ (04-security-mdm.md §1.2).

  /**
   * Ключ подписи в зашифрованном виде (AES-256-GCM; ключ шифрования — контурный env-секрет
   * {@code QMDM_AUTH_KEY_ENC_KEY}). Сервер расшифровывает его для вычисления HMAC при проверке
   * подписи. Открытым текстом НЕ хранится.
   */
  @Column(name = "auth_key_enc")
  private String authKeyEnc;

  /** SHA-256 (hex) от ключа подписи — быстрые операции и страховка. Не «ключ подписи». */
  @Column(name = "auth_key_hash", length = 64)
  private String authKeyHash;

  /** Когда ключ выдан/ротирован. */
  @Column(name = "auth_key_issued_at")
  private LocalDateTime authKeyIssuedAt;

  /** Версия ключа (растёт при ротации). */
  @Column(name = "auth_key_version", nullable = false)
  private Integer authKeyVersion = 0;
}
