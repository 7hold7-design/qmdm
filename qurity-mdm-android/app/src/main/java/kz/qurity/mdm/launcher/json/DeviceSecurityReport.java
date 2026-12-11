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

import java.util.List;

/**
 * Отчёт устройства о состоянии безопасности (G9):
 * {@code POST /rest/devicesecurity/public/{number}}.
 *
 * <p>Сервер использует его для проверки выполнения требований политики
 * (шифрование, always-on VPN, наличие CA) и для оценки соответствия.
 * <b>Секретов не содержит</b> — только состояние и счётчики.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class DeviceSecurityReport {

    /** Статус шифрования: ENCRYPTED / UNENCRYPTED / UNKNOWN. */
    private String encryptionStatus;
    private Boolean vpnActive;
    private String vpnPackage;
    private Integer caCount;
    private List<String> installedCaSha256;

    /** MAC сопряжённых Bluetooth-устройств (Bluetooth allowlist, V43) — для compliance. */
    private List<String> bondedBluetoothDevices;

    /**
     * Обнаружен ли root / незащищённая сборка ОС (compliance {@code DEVICE_ROOTED}).
     * {@code null} у клиентов, которые поле не отправляют (совместимость).
     */
    private Boolean rooted;

    /**
     * Включён ли второй фактор (TOTP) на устройстве — информационный факт для карточки
     * в панели (V49, `plan-device-totp-status.md`). Передаётся только «включён/выключен»:
     * секрет и коды восстановления остаются на устройстве (ADR-015 §3a.1).
     */
    private Boolean totpEnabled;

    public String getEncryptionStatus() {
        return encryptionStatus;
    }

    public void setEncryptionStatus(String encryptionStatus) {
        this.encryptionStatus = encryptionStatus;
    }

    public Boolean getVpnActive() {
        return vpnActive;
    }

    public void setVpnActive(Boolean vpnActive) {
        this.vpnActive = vpnActive;
    }

    public String getVpnPackage() {
        return vpnPackage;
    }

    public void setVpnPackage(String vpnPackage) {
        this.vpnPackage = vpnPackage;
    }

    public Integer getCaCount() {
        return caCount;
    }

    public void setCaCount(Integer caCount) {
        this.caCount = caCount;
    }

    public List<String> getInstalledCaSha256() {
        return installedCaSha256;
    }

    public void setInstalledCaSha256(List<String> installedCaSha256) {
        this.installedCaSha256 = installedCaSha256;
    }

    public List<String> getBondedBluetoothDevices() {
        return bondedBluetoothDevices;
    }

    public void setBondedBluetoothDevices(List<String> bondedBluetoothDevices) {
        this.bondedBluetoothDevices = bondedBluetoothDevices;
    }

    public Boolean getRooted() {
        return rooted;
    }

    public void setRooted(Boolean rooted) {
        this.rooted = rooted;
    }

    public Boolean getTotpEnabled() {
        return totpEnabled;
    }

    public void setTotpEnabled(Boolean totpEnabled) {
        this.totpEnabled = totpEnabled;
    }
}
