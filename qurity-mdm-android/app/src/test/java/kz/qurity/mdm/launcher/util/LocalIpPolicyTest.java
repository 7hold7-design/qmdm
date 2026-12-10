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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Тесты правила выбора локального IP ({@link LocalIpPolicy}).
 *
 * <p>Почему это важно: ошибка в правиле либо не покажет IP при мобильном соединении (исходный дефект),
 * либо подставит в поле «Мобильная связь» Wi-Fi-адрес — администратор будет искать несуществующую сеть.
 */
public class LocalIpPolicyTest {

    private static InetAddress addr(String literal) {
        try {
            return InetAddress.getByName(literal);
        } catch (UnknownHostException e) {
            throw new IllegalStateException("Тестовый адрес не разобран: " + literal, e);
        }
    }

    private static LocalIpPolicy.Candidate candidate(String iface, String literal) {
        return new LocalIpPolicy.Candidate(iface, addr(literal));
    }

    @Test
    public void mobileInterfaceNamesAreRecognized() {
        assertTrue(LocalIpPolicy.isMobileInterface("rmnet_data0"));
        assertTrue(LocalIpPolicy.isMobileInterface("ccmni0"));
        assertTrue(LocalIpPolicy.isMobileInterface("pdp0"));
        assertTrue(LocalIpPolicy.isMobileInterface("wwan0"));
        assertTrue(LocalIpPolicy.isMobileInterface("RMNET_DATA1"));
        assertFalse(LocalIpPolicy.isMobileInterface("wlan0"));
        assertFalse(LocalIpPolicy.isMobileInterface("eth0"));
        assertFalse(LocalIpPolicy.isMobileInterface("dummy0"));
        assertFalse(LocalIpPolicy.isMobileInterface(null));
    }

    @Test
    public void loopbackLinkLocalAndIpv6AreNotUsable() {
        assertTrue(LocalIpPolicy.isUsableIpv4(addr("10.20.30.40")));
        assertTrue(LocalIpPolicy.isUsableIpv4(addr("192.168.1.5")));
        assertFalse(LocalIpPolicy.isUsableIpv4(addr("127.0.0.1")));
        assertFalse(LocalIpPolicy.isUsableIpv4(addr("169.254.10.10")));
        assertFalse(LocalIpPolicy.isUsableIpv4(addr("0.0.0.0")));
        assertFalse(LocalIpPolicy.isUsableIpv4(addr("fe80::1")));
        assertFalse(LocalIpPolicy.isUsableIpv4(addr("2a00:1450:4001::1")));
    }

    @Test
    public void picksMobileIpv4() {
        List<LocalIpPolicy.Candidate> candidates = Arrays.asList(
                candidate("dummy0", "192.0.0.1"),
                candidate("rmnet_data0", "10.64.12.34"));
        assertEquals("10.64.12.34", LocalIpPolicy.pickMobileIpv4(candidates));
    }

    @Test
    public void skipsUnusableAddressOnMobileInterface() {
        List<LocalIpPolicy.Candidate> candidates = Arrays.asList(
                candidate("rmnet_data0", "169.254.1.1"),
                candidate("rmnet_data1", "10.11.12.13"));
        assertEquals("10.11.12.13", LocalIpPolicy.pickMobileIpv4(candidates));
    }

    @Test
    public void wifiAddressIsNeverReportedAsMobile() {
        List<LocalIpPolicy.Candidate> candidates = Arrays.asList(
                candidate("wlan0", "192.168.1.20"),
                candidate("eth0", "172.16.0.7"));
        assertNull(LocalIpPolicy.pickMobileIpv4(candidates));
    }

    @Test
    public void noCandidatesMeansNoValue() {
        assertNull(LocalIpPolicy.pickMobileIpv4(null));
        assertNull(LocalIpPolicy.pickMobileIpv4(new ArrayList<LocalIpPolicy.Candidate>()));
    }

    @Test
    public void nullAndEmptyCandidatesAreSkipped() {
        List<LocalIpPolicy.Candidate> candidates = new ArrayList<>();
        candidates.add(null);
        candidates.add(candidate("wlan0", "192.168.1.20"));
        candidates.add(candidate("ccmni0", "100.64.5.6"));
        assertEquals("100.64.5.6", LocalIpPolicy.pickMobileIpv4(candidates));
    }

    @Test
    public void firstUsableMobileAddressWins() {
        List<LocalIpPolicy.Candidate> candidates = Arrays.asList(
                candidate("rmnet_data0", "10.0.0.2"),
                candidate("rmnet_data1", "10.0.0.3"));
        assertEquals("10.0.0.2", LocalIpPolicy.pickMobileIpv4(candidates));
    }
}
