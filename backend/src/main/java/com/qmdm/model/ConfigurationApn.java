package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Точка доступа (APN) конфигурации.
 *
 * <p>Дочерняя сущность конфигурации (миграция V39): список APN сохраняется полной
 * заменой, как {@link ConfigurationFile} и {@link ConfigurationAction}. На устройстве
 * применяется как override APN через {@code DevicePolicyManager} (Device Owner, API 28+).
 *
 * <p><b>Секреты.</b> {@code password} — учётные данные операторской авторизации APN.
 * Хранится как принятый в проекте {@code Configuration#wifiPassword}, но в логи не
 * попадает (см. {@code 04-security-mdm.md} §1.2).
 */
@Entity
@Table(name = "configuration_apns")
@Data
@NoArgsConstructor
public class ConfigurationApn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne
    @JoinColumn(name = "configuration_id")
    private Configuration configuration;

    /** Отображаемое имя точки доступа ({@code ApnSetting.entryName}). */
    @Column(name = "entry_name")
    private String entryName;

    /** Точка доступа ({@code ApnSetting.apn}). */
    @Column(name = "apn")
    private String apn;

    /** Код страны оператора (MCC). Вместе с {@code mnc} образует operatorNumeric. */
    @Column(name = "mcc")
    private String mcc;

    /** Код сети оператора (MNC). */
    @Column(name = "mnc")
    private String mnc;

    /** Тип авторизации: 0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP. */
    @Column(name = "auth_type")
    private Integer authType;

    /** Имя пользователя APN. */
    @Column(name = "user_name")
    private String user;

    /** Пароль APN — учётные данные, не логируется. */
    @Column(name = "password")
    private String password;

    /** HTTP-прокси APN. */
    @Column(name = "proxy_host")
    private String proxyHost;

    /** Порт HTTP-прокси APN. */
    @Column(name = "proxy_port")
    private Integer proxyPort;

    /** MMSC URL. */
    @Column(name = "mmsc")
    private String mmsc;

    /** MMS-прокси. */
    @Column(name = "mms_proxy_host")
    private String mmsProxyHost;

    /** Порт MMS-прокси. */
    @Column(name = "mms_proxy_port")
    private Integer mmsProxyPort;

    /** Битовая маска {@code TelephonyManager.TYPE_*} (1 = default). */
    @Column(name = "apn_types")
    private Integer apnTypes;

    /** Протокол: 0 IP, 1 IPV6, 2 IPV4V6. */
    @Column(name = "protocol")
    private Integer protocol;

    /** Протокол в роуминге: 0 IP, 1 IPV6, 2 IPV4V6. */
    @Column(name = "roaming_protocol")
    private Integer roamingProtocol;

    /** Битовая маска {@code NETWORK_TYPE_*} ({@code null} — без ограничения). */
    @Column(name = "network_type_bitmask")
    private Integer networkTypeBitmask;

    /** Признак «носитель включён» ({@code ApnSetting.carrierEnabled}). */
    @Column(name = "carrier_enabled")
    private Boolean carrierEnabled;

    /** MTU для IPv4 — только API 33+ (Android 13). */
    @Column(name = "mtu_v4")
    private Integer mtuV4;

    /** MTU для IPv6 — только API 33+ (Android 13). */
    @Column(name = "mtu_v6")
    private Integer mtuV6;

    @Column(name = "last_update")
    private Long lastUpdate;
}
