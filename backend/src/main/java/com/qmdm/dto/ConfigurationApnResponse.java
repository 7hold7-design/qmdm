package com.qmdm.dto;

import lombok.Data;

/**
 * Точка доступа (APN) в ответе панели. Набор полей совпадает с
 * {@link ConfigurationApnRequest}, плюс идентификатор записи.
 */
@Data
public class ConfigurationApnResponse {

    private Long id;
    private String entryName;
    private String apn;
    private String mcc;
    private String mnc;
    private Integer authType;
    private String user;
    /** Учётные данные APN: возвращаются панели для редактирования, в логи не пишутся. */
    private String password;
    private String proxyHost;
    private Integer proxyPort;
    private String mmsc;
    private String mmsProxyHost;
    private Integer mmsProxyPort;
    private Integer apnTypes;
    private Integer protocol;
    private Integer roamingProtocol;
    private Integer networkTypeBitmask;
    private Boolean carrierEnabled;
    private Integer mtuV4;
    private Integer mtuV6;
    private Long lastUpdate;
}
