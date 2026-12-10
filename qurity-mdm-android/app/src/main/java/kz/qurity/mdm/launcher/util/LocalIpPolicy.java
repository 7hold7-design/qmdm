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

package kz.qurity.mdm.launcher.util;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.List;

/**
 * Выбор локального IP-адреса устройства для «Детальной информации».
 *
 * <p><b>Зачем правило.</b> В детальной информации поле {@code mobile.ip} не заполнялось вообще
 * (мобильная ветка писала только оператора/номер/IMSI/RSSI/трафик), поэтому при подключении через
 * мобильную сеть панель показывала «пустой IP»: Wi-Fi-адрес отсутствует, а {@code device.ip}
 * (внешний IP из заголовка {@code X-IP-Address}) сервер может не вернуть.
 *
 * <p>Класс чистый — никаких Android-API: адреса и имена интерфейсов приходят снаружи, поэтому
 * правило покрыто JVM-тестами ({@code LocalIpPolicyTest}, паттерн {@code FileAccessPolicy}).
 *
 * <p>Отбираем <b>только IPv4</b>: панель и оператор работают с ним; при отсутствии IPv4 строку
 * оставляем пустой, как и раньше (никаких «полуадресов»).
 */
public final class LocalIpPolicy {

    /** Префиксы имён мобильных интерфейсов у распространённых вендоров модемов. */
    private static final String[] MOBILE_INTERFACE_PREFIXES = {"rmnet", "ccmni", "pdp", "wwan", "seth_lte"};

    private LocalIpPolicy() {
    }

    /** Кандидат на роль адреса: имя интерфейса и его адрес. */
    public static final class Candidate {
        private final String interfaceName;
        private final InetAddress address;

        public Candidate(String interfaceName, InetAddress address) {
            this.interfaceName = interfaceName;
            this.address = address;
        }

        public String getInterfaceName() {
            return interfaceName;
        }

        public InetAddress getAddress() {
            return address;
        }
    }

    /** Похоже ли имя интерфейса на мобильный (модемный). */
    public static boolean isMobileInterface(String interfaceName) {
        if (interfaceName == null) {
            return false;
        }
        String name = interfaceName.toLowerCase();
        for (String prefix : MOBILE_INTERFACE_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Годится ли адрес как «IP устройства».
     *
     * <p>Отбрасываем всё, что заведомо не является адресом выхода в сеть: не-IPv4, loopback,
     * link-local (169.254.x.x) и «любой» адрес (0.0.0.0).
     */
    public static boolean isUsableIpv4(InetAddress address) {
        if (!(address instanceof Inet4Address)) {
            return false;
        }
        if (address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isAnyLocalAddress()) {
            return false;
        }
        return address.getHostAddress() != null && !address.getHostAddress().isEmpty();
    }

    /**
     * IPv4-адрес мобильного соединения или {@code null}, если его нет.
     *
     * <p>Возвращает адрес <b>только</b> мобильного интерфейса: подставлять в поле «Мобильная связь»
     * Wi-Fi/Ethernet-адрес нельзя — это вводило бы администратора в заблуждение.
     */
    public static String pickMobileIpv4(List<Candidate> candidates) {
        if (candidates == null) {
            return null;
        }
        for (Candidate candidate : candidates) {
            if (candidate == null || !isMobileInterface(candidate.getInterfaceName())) {
                continue;
            }
            if (isUsableIpv4(candidate.getAddress())) {
                return candidate.getAddress().getHostAddress();
            }
        }
        return null;
    }
}
