package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * Точка доступа (APN) для устройства (контур {@code /rest/**}, V39).
 *
 * <p>Устройство применяет записи как override APN ({@code DevicePolicyManager},
 * Device Owner, API 28+): {@code entryName}/поля → {@code ApnSetting.Builder}.
 *
 * <p><b>Секрет.</b> {@code password} — учётные данные операторской авторизации;
 * передаётся по подписанному HTTPS-каналу, но не логируется ({@code 04-security-mdm.md} §1.2).
 *
 * <p>{@code @JsonIgnoreProperties(ignoreUnknown = true)} — старые APK не сломаются,
 * если сервер добавит поля (обратная совместимость контура устройств).
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ApnSettings {

    private String entryName;
    private String apn;
    private String mcc;
    private String mnc;
    /** 0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP. */
    private Integer authType;
    private String user;
    private String password;
    private String proxyHost;
    private Integer proxyPort;
    private String mmsc;
    private String mmsProxyHost;
    private Integer mmsProxyPort;
    /** Битовая маска {@code TelephonyManager.TYPE_*} (1 = default). */
    private Integer apnTypes;
    /** 0 IP, 1 IPV6, 2 IPV4V6. */
    private Integer protocol;
    private Integer roamingProtocol;
    private Integer networkTypeBitmask;
    private Boolean carrierEnabled;
    private Integer mtuV4;
    private Integer mtuV6;
    private Long lastUpdate;
}
