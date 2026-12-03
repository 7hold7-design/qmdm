/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Точка доступа (APN) из конфигурации сервера (миграция V39).
 *
 * <p>Поля соответствуют Java DTO {@code com.qmdm.dto.hmdm.ApnSettings}. Запись применяется
 * на устройстве как override APN ({@code DevicePolicyManager}, Device Owner, API 28+).
 *
 * <p><b>Секрет.</b> {@code password} — учётные данные операторской авторизации. Он не пишется
 * в логи ни при каких обстоятельствах ({@code 04-security-mdm.md} §1.2), включая сообщения
 * об ошибках применения APN.
 *
 * <p>{@code @JsonIgnoreProperties(ignoreUnknown = true)} — устойчивость к новым полям сервера
 * (контур устройств обязан быть обратно совместимым).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ApnSettings {

    private String entryName;
    private String apn;
    private String mcc;
    private String mnc;
    /** 0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP. */
    private Integer authType;
    private String user;
    /** Учётные данные APN — не логируются. */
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

    public String getEntryName() {
        return entryName;
    }

    public void setEntryName(String entryName) {
        this.entryName = entryName;
    }

    public String getApn() {
        return apn;
    }

    public void setApn(String apn) {
        this.apn = apn;
    }

    public String getMcc() {
        return mcc;
    }

    public void setMcc(String mcc) {
        this.mcc = mcc;
    }

    public String getMnc() {
        return mnc;
    }

    public void setMnc(String mnc) {
        this.mnc = mnc;
    }

    public Integer getAuthType() {
        return authType;
    }

    public void setAuthType(Integer authType) {
        this.authType = authType;
    }

    public String getUser() {
        return user;
    }

    public void setUser(String user) {
        this.user = user;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getProxyHost() {
        return proxyHost;
    }

    public void setProxyHost(String proxyHost) {
        this.proxyHost = proxyHost;
    }

    public Integer getProxyPort() {
        return proxyPort;
    }

    public void setProxyPort(Integer proxyPort) {
        this.proxyPort = proxyPort;
    }

    public String getMmsc() {
        return mmsc;
    }

    public void setMmsc(String mmsc) {
        this.mmsc = mmsc;
    }

    public String getMmsProxyHost() {
        return mmsProxyHost;
    }

    public void setMmsProxyHost(String mmsProxyHost) {
        this.mmsProxyHost = mmsProxyHost;
    }

    public Integer getMmsProxyPort() {
        return mmsProxyPort;
    }

    public void setMmsProxyPort(Integer mmsProxyPort) {
        this.mmsProxyPort = mmsProxyPort;
    }

    public Integer getApnTypes() {
        return apnTypes;
    }

    public void setApnTypes(Integer apnTypes) {
        this.apnTypes = apnTypes;
    }

    public Integer getProtocol() {
        return protocol;
    }

    public void setProtocol(Integer protocol) {
        this.protocol = protocol;
    }

    public Integer getRoamingProtocol() {
        return roamingProtocol;
    }

    public void setRoamingProtocol(Integer roamingProtocol) {
        this.roamingProtocol = roamingProtocol;
    }

    public Integer getNetworkTypeBitmask() {
        return networkTypeBitmask;
    }

    public void setNetworkTypeBitmask(Integer networkTypeBitmask) {
        this.networkTypeBitmask = networkTypeBitmask;
    }

    public Boolean getCarrierEnabled() {
        return carrierEnabled;
    }

    public void setCarrierEnabled(Boolean carrierEnabled) {
        this.carrierEnabled = carrierEnabled;
    }

    public Integer getMtuV4() {
        return mtuV4;
    }

    public void setMtuV4(Integer mtuV4) {
        this.mtuV4 = mtuV4;
    }

    public Integer getMtuV6() {
        return mtuV6;
    }

    public void setMtuV6(Integer mtuV6) {
        this.mtuV6 = mtuV6;
    }

    public Long getLastUpdate() {
        return lastUpdate;
    }

    public void setLastUpdate(Long lastUpdate) {
        this.lastUpdate = lastUpdate;
    }
}
