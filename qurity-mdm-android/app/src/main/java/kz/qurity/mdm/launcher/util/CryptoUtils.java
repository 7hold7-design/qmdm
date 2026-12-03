/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2019 Headwind Solutions LLC (http://h-sms.com)
 * Modified by Qurity MDM: rebranded and modified for Qurity MDM (see NOTICE).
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

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class CryptoUtils {

    private static final String SHA_256 = "SHA-256";
    private static final String MD5 = "MD5";

    /**
     * Контрольная сумма файла — <b>SHA-256</b> (hex, нижний регистр).
     *
     * <p>Ранее использовался MD5 (находка MobSF «MD5 is a weak hash»). MD5 остался только для
     * <b>проверки уже сохранённых значений</b>: см. {@link #matchesChecksum(InputStream, String)}.
     */
    public static String calculateChecksum(InputStream fileContent) {
        byte[] digest = digestOne(SHA_256, fileContent);
        return digest == null ? null : toHex(digest);
    }

    /** MD5 содержимого — только для совместимости с конфигурациями, сохранёнными до 2026-11-29. */
    public static String calculateMd5(InputStream fileContent) {
        byte[] digest = digestOne(MD5, fileContent);
        return digest == null ? null : toHex(digest);
    }

    /**
     * Совпадает ли содержимое файла с ожидаемой контрольной суммой.
     *
     * <p>Алгоритм выбирается по длине строки: 64 символа — SHA-256 (новый формат сервера),
     * 32 — MD5 (значение из конфигурации, сохранённой ранее). Так переход на SHA-256 не
     * заставляет парк заново скачивать все файлы. Содержимое читается <b>один раз</b>.
     *
     * <p>Пустое ожидание → {@code false} (файл считается не подтверждённым) — это сохранённое
     * поведение прежнего кода: без эталона файл переустанавливается, а не принимается «на веру».
     */
    public static boolean matchesChecksum(InputStream fileContent, String expectedChecksum) {
        if (expectedChecksum == null || expectedChecksum.trim().isEmpty()) {
            return false;
        }
        String expected = expectedChecksum.trim();
        byte[] digest = digestOne(expected.length() == 32 ? MD5 : SHA_256, fileContent);
        return digest != null && toHex(digest).equalsIgnoreCase(expected);
    }

    /** Считает один дайджест стримом (8 КБ буфер), не читая файл в память целиком. */
    private static byte[] digestOne(String algorithm, InputStream fileContent) {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
            return null;
        }
        try (InputStream is = new BufferedInputStream(fileContent);
             DigestInputStream dis = new DigestInputStream(is, md)) {
            byte[] buffer = new byte[8192];
            while (dis.read(buffer) != -1) {
                // digest накапливается самим DigestInputStream при чтении
            }
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
        return md.digest();
    }

    /** Байты → hex (нижний регистр, без зависимости от BigInteger). */
    private static String toHex(byte[] digest) {
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
