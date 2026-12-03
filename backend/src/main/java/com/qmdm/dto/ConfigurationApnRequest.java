package com.qmdm.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Точка доступа (APN) в запросе панели.
 *
 * <p>Данные из панели считаются недоверенными: длины строк и диапазоны числовых полей
 * ограничены bean-валидацией, а нормализация (реестры значений, дедупликация, парсинг
 * числовых строк) выполняется в {@code ConfigurationService} (см. {@code 02-server-backend.md} §2).
 *
 * <p><b>Секрет.</b> {@code password} — учётные данные операторской авторизации APN.
 * Валидируется по длине, но не логируется никогда ({@code 04-security-mdm.md} §1.2).
 */
@Data
public class ConfigurationApnRequest {

    @Size(max = 255, message = "apnSettings.entryName: не более 255 символов")
    private String entryName;

    @Size(max = 255, message = "apnSettings.apn: не более 255 символов")
    private String apn;

    /** MCC — 2–3 цифры, либо пусто. */
    @Pattern(regexp = "^$|^\\d{2,3}$", message = "apnSettings.mcc: 2–3 цифры")
    private String mcc;

    /** MNC — 2–3 цифры, либо пусто. */
    @Pattern(regexp = "^$|^\\d{2,3}$", message = "apnSettings.mnc: 2–3 цифры")
    private String mnc;

    /** 0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP. */
    @Min(value = 0, message = "apnSettings.authType: 0–3")
    @Max(value = 3, message = "apnSettings.authType: 0–3")
    private Integer authType;

    @Size(max = 255, message = "apnSettings.user: не более 255 символов")
    private String user;

    @Size(max = 255, message = "apnSettings.password: не более 255 символов")
    private String password;

    @Size(max = 255, message = "apnSettings.proxyHost: не более 255 символов")
    private String proxyHost;

    @Min(value = 1, message = "apnSettings.proxyPort: 1–65535")
    @Max(value = 65535, message = "apnSettings.proxyPort: 1–65535")
    private Integer proxyPort;

    @Size(max = 512, message = "apnSettings.mmsc: не более 512 символов")
    private String mmsc;

    @Size(max = 255, message = "apnSettings.mmsProxyHost: не более 255 символов")
    private String mmsProxyHost;

    @Min(value = 1, message = "apnSettings.mmsProxyPort: 1–65535")
    @Max(value = 65535, message = "apnSettings.mmsProxyPort: 1–65535")
    private Integer mmsProxyPort;

    /** Битовая маска {@code TelephonyManager.TYPE_*} (1 = default). */
    @Min(value = 0, message = "apnSettings.apnTypes: неотрицательная маска")
    private Integer apnTypes;

    /** 0 IP, 1 IPV6, 2 IPV4V6. */
    @Min(value = 0, message = "apnSettings.protocol: 0–2")
    @Max(value = 2, message = "apnSettings.protocol: 0–2")
    private Integer protocol;

    /** 0 IP, 1 IPV6, 2 IPV4V6. */
    @Min(value = 0, message = "apnSettings.roamingProtocol: 0–2")
    @Max(value = 2, message = "apnSettings.roamingProtocol: 0–2")
    private Integer roamingProtocol;

    /** Битовая маска {@code NETWORK_TYPE_*} ({@code null} — все типы). */
    @Min(value = 0, message = "apnSettings.networkTypeBitmask: неотрицательная маска")
    private Integer networkTypeBitmask;

    private Boolean carrierEnabled;

    /** MTU для IPv4 (только API 33+ (Android 13)). */
    @Min(value = 0, message = "apnSettings.mtuV4: 0–65535")
    @Max(value = 65535, message = "apnSettings.mtuV4: 0–65535")
    private Integer mtuV4;

    /** MTU для IPv6 (только API 33+ (Android 13)). */
    @Min(value = 0, message = "apnSettings.mtuV6: 0–65535")
    @Max(value = 65535, message = "apnSettings.mtuV6: 0–65535")
    private Integer mtuV6;

    private Long lastUpdate;
}
