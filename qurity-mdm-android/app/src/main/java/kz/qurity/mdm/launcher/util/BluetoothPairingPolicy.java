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

import java.util.List;
import java.util.Locale;

/**
 * Bluetooth allowlist — решение об авто-подтверждении сопряжения (чистые функции).
 *
 * <p><b>Зачем.</b> Телефон-initiated {@link android.bluetooth.BluetoothDevice#createBond()} доходит до
 * {@code BOND_BONDING}, но завершается в {@code BONDED} только после подтверждения запроса сопряжения.
 * В киоске подтвердить его некому, поэтому приложение отвечает на системный broadcast
 * {@code BluetoothDevice.ACTION_PAIRING_REQUEST}. <b>Подтверждать вслепую нельзя</b> — это открыло бы
 * сопряжение с любым устройством рядом, поэтому решение строго ограничено:
 * только при включённой политике ({@code enforce}) и только для MAC из allowlist, и только для
 * вариантов сопряжения, подтверждаемых «галочкой» (Just Works); PIN/passkey требуют кода, который нам
 * неизвестен.
 *
 * <p>Класс без Android-типов (как {@link BluetoothPolicy}) — логика покрыта JVM-тестом.
 */
public final class BluetoothPairingPolicy {

    private BluetoothPairingPolicy() {
    }

    /** Что делать с очередным запросом сопряжения. */
    public enum Decision {
        /** Авто-подтвердить сопряжение ({@code setPairingConfirmation(true)}). */
        CONFIRM,
        /** Политика выключена — не вмешиваемся. */
        IGNORE_DISABLED,
        /** Устройство не в allowlist — не вмешиваемся (запрос остаётся системе). */
        IGNORE_NOT_ALLOWED,
        /** Вариант требует ввода кода (PIN/passkey) — подтвердить программно нельзя. */
        IGNORE_VARIANT
    }

    /**
     * Решение об авто-подтверждении сопряжения.
     *
     * @param enforce           включён ли режим allowlist
     * @param mac               MAC инициатора сопряжения (может быть {@code null}/пустым)
     * @param allowlistRaw      строка allowlist как с сервера ({@code <метка>|<MAC>} на строку)
     * @param confirmableVariant {@code true} для вариантов, подтверждаемых «галочкой» (Just Works)
     */
    public static Decision decide(boolean enforce, String mac, String allowlistRaw,
                                  boolean confirmableVariant) {
        if (!enforce) {
            return Decision.IGNORE_DISABLED;
        }
        if (mac == null || mac.trim().isEmpty()) {
            return Decision.IGNORE_NOT_ALLOWED;
        }
        List<String> allowed = BluetoothPolicy.allowedMacs(allowlistRaw);
        if (!allowed.contains(mac.trim().toUpperCase(Locale.ROOT))) {
            return Decision.IGNORE_NOT_ALLOWED;
        }
        if (!confirmableVariant) {
            return Decision.IGNORE_VARIANT;
        }
        return Decision.CONFIRM;
    }

    /**
     * Маскирует MAC для лога: виден только последний октет ({@code XX:XX:XX:XX:XX:3E}).
     * Полный MAC периферии в журнал не выводим (04-security-mdm.md §1.2).
     */
    public static String maskMac(String mac) {
        if (mac == null) {
            return "null";
        }
        String m = mac.trim();
        if (m.length() <= 2) {
            return "XX";
        }
        return "XX:XX:XX:XX:XX:" + m.substring(m.length() - 2).toUpperCase(Locale.ROOT);
    }
}
