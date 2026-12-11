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

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

import kz.qurity.mdm.launcher.helper.CryptoHelper;

/**
 * TOTP (RFC 6238) — чистая логика, без зависимостей от Android (JVM-тестируемая).
 *
 * <p><b>Алгоритмы.</b> Поддерживаются HMAC-SHA-1 и HMAC-SHA-256 (RFC 6238 разрешает оба).
 * По умолчанию {@link Algorithm#SHA256}: он позволяет хранить секрет как
 * <b>неэкспортируемый ключ Android Keystore</b> (Keystore запрещает дайджесты &lt; 224 бит,
 * поэтому HMAC-SHA-1 аппаратно недоступен). SHA-1 оставлен для совместимости с
 * аутентификаторами, которые понимают только его.
 *
 * <p><b>Безопасность.</b> Класс никогда не логирует секреты и коды. Сравнение кода —
 * constant-time. Секрет принимается как {@code byte[]} (для векторов RFC) либо как Base32.
 */
public final class TotpPolicy {

    /** Алгоритм HMAC-подписи TOTP. */
    public enum Algorithm {
        /** HMAC-SHA-1 — максимальная совместимость с аутентификаторами. */
        SHA1("HmacSHA1", "SHA1", 20),
        /** HMAC-SHA-256 (по умолчанию) — аппаратный Keystore-HMAC возможен. */
        SHA256("HmacSHA256", "SHA256", 32);

        /** Имя алгоритма для {@link javax.crypto.Mac}. */
        public final String macAlgorithm;
        /** Имя алгоритма для {@code otpauth://} и для хранения настроек. */
        public final String otpauthName;
        /** Рекомендуемая длина секрета в байтах. */
        public final int defaultSecretBytes;

        Algorithm(String macAlgorithm, String otpauthName, int defaultSecretBytes) {
            this.macAlgorithm = macAlgorithm;
            this.otpauthName = otpauthName;
            this.defaultSecretBytes = defaultSecretBytes;
        }

        /** Разбор имени алгоритма (регистр не важен); неизвестное → {@link #SHA256}. */
        public static Algorithm fromName(String name) {
            if (name == null) {
                return SHA256;
            }
            String n = name.trim().toUpperCase(Locale.US).replace("-", "");
            if ("SHA1".equals(n) || "SHA".equals(n)) {
                return SHA1;
            }
            if ("SHA256".equals(n) || "SHA2".equals(n)) {
                return SHA256;
            }
            return SHA256;
        }
    }

    /** Шаг времени по умолчанию, секунды (RFC 6238: 30). */
    public static final int STEP_SECONDS = 30;
    /** Количество цифр в коде по умолчанию (RFC 6238: 6). */
    public static final int DIGITS = 6;
    /** Окно допуска по времени: ±1 шаг (компенсация дрейфа часов). */
    public static final int WINDOW_STEPS = 1;
    /** Длина кода восстановления. */
    public static final int RECOVERY_LENGTH = 10;

    /** Алфавит Base32 (RFC 4648). */
    private static final char[] B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
    /**
     * Алфавит кода восстановления — ТОЛЬКО цифры (2026-12-11).
     *
     * <p>Причина: на киосках встречаются раскладки/IME, где буквы в поле не вводятся вовсе
     * (прогон 2026-12-11: цифровые коды вводились, буквенные — нет), а код восстановления —
     * путь спасения при утере телефона, поэтому обязан вводиться на любом устройстве.
     * 10 цифр (≈ 2^33) для одноразового кода с лимитом попыток достаточно.
     */
    private static final char[] RECOVERY_DIGITS = "0123456789".toCharArray();

    private TotpPolicy() {
        // утилитный класс
    }

    // ------------------------------------------------------------------
    // Base32 (RFC 4648) — в JDK/Android его нет
    // ------------------------------------------------------------------

    /** Кодирует байты в Base32 без padding (формат {@code otpauth}). */
    public static String base32Encode(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                sb.append(B32[(buffer >> (bitsLeft - 5)) & 0x1F]);
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            sb.append(B32[(buffer << (5 - bitsLeft)) & 0x1F]);
        }
        return sb.toString();
    }

    /**
     * Декодирует Base32 (регистр не важен, пробелы/дефисы/padding игнорируются).
     *
     * @return байты либо {@code null}, если строка некорректна
     */
    public static byte[] base32Decode(String value) {
        if (value == null) {
            return null;
        }
        String s = normalizeSecret(value);
        if (s.isEmpty()) {
            return null;
        }
        byte[] out = new byte[s.length() * 5 / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int idx = 0;
        for (int i = 0; i < s.length(); i++) {
            int val = base32Value(s.charAt(i));
            if (val < 0) {
                return null;
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out[idx++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return idx == out.length ? out : Arrays.copyOf(out, idx);
    }

    /** Нормализация Base32-секрета: верхний регистр, без пробелов/дефисов/padding. */
    public static String normalizeSecret(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[\\s=-]", "").toUpperCase(Locale.US);
    }

    private static int base32Value(char c) {
        for (int i = 0; i < B32.length; i++) {
            if (B32[i] == c) {
                return i;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------
    // Генерация секретов (источник случайности инжектится — тесты детерминированы)
    // ------------------------------------------------------------------

    /**
     * Генерирует секрет TOTP (в продакшене передавать {@link java.security.SecureRandom}).
     *
     * @return секрет в Base32 (без padding)
     */
    public static String generateSecret(Algorithm algorithm, Random random) {
        Algorithm alg = algorithm == null ? Algorithm.SHA256 : algorithm;
        byte[] bytes = new byte[alg.defaultSecretBytes];
        random.nextBytes(bytes);
        return base32Encode(bytes);
    }

    /** Генерирует одноразовый код восстановления ({@link #RECOVERY_LENGTH} символов). */
    public static String generateRecoveryCode(Random random) {
        StringBuilder sb = new StringBuilder(RECOVERY_LENGTH);
        for (int i = 0; i < RECOVERY_LENGTH; i++) {
            sb.append(RECOVERY_DIGITS[random.nextInt(RECOVERY_DIGITS.length)]);
        }
        return sb.toString();
    }
    // ------------------------------------------------------------------
    // Ядро RFC 6238
    // ------------------------------------------------------------------

    /** Номер шага времени для момента {@code timeSeconds}. */
    public static long stepAt(long timeSeconds, int stepSeconds) {
        int step = stepSeconds <= 0 ? STEP_SECONDS : stepSeconds;
        return Math.floorDiv(timeSeconds, step);
    }

    /**
     * Переводит epoch-миллисекунды ({@code System.currentTimeMillis()}) в epoch-секунды.
     *
     * <p><b>Зачем отдельный метод:</b> арифметика TOTP (RFC 6238) работает в секундах, а UI и
     * счётчик попыток — в миллисекундах. Передача миллисекунд туда, где ожидаются секунды, даёт
     * шаг, умноженный на 1000 (код никогда не совпадёт) — дефект, найденный прогоном на устройстве
     * 2026-12-11. Поэтому перевод выполняется явно и покрыт тестом.
     */
    public static long secondsOfMillis(long epochMillis) {
        return Math.floorDiv(epochMillis, 1000L);
    }

    /**
     * Код для байтового секрета (векторы RFC задают секрет именно байтами).
     *
     * @return код из {@code digits} цифр либо {@code null}
     */
    public static String code(byte[] secret, long timeSeconds, int stepSeconds, int digits, Algorithm algorithm) {
        if (secret == null || secret.length == 0) {
            return null;
        }
        int d = digits <= 0 ? DIGITS : digits;
        Algorithm alg = algorithm == null ? Algorithm.SHA256 : algorithm;
        byte[] hash = CryptoHelper.hmac(alg.macAlgorithm, secret, counterBytes(stepAt(timeSeconds, stepSeconds)));
        if (hash == null || hash.length == 0) {
            return null;
        }
        return codeAtHash(hash, d);
    }

    /**
     * Код из готового HMAC (динамическая усечка HOTP). Нужен, когда HMAC считает Keystore
     * (секрет — неэкспортируемый ключ) и «сырого» секрета в памяти приложения нет.
     */
    public static String codeAtHash(byte[] hash, int digits) {
        int d = digits <= 0 ? DIGITS : digits;
        if (hash == null || hash.length == 0) {
            return null;
        }
        int offset = hash[hash.length - 1] & 0x0F;
        if (offset + 4 > hash.length) {
            return null;
        }
        int binary = ((hash[offset] & 0x7F) << 24)
                | ((hash[offset + 1] & 0xFF) << 16)
                | ((hash[offset + 2] & 0xFF) << 8)
                | (hash[offset + 3] & 0xFF);
        return padLeft(binary % powerOfTen(d), d);
    }

    /** Код для Base32-секрета (обёртка над {@link #code(byte[], long, int, int, Algorithm)}). */
    public static String code(String secretBase32, long timeSeconds, int stepSeconds, int digits, Algorithm algorithm) {
        return code(base32Decode(secretBase32), timeSeconds, stepSeconds, digits, algorithm);
    }

    /** Проверяет формат кода: ровно {@code digits} цифр. */
    public static boolean isCodeWellFormed(String code, int digits) {
        int d = digits <= 0 ? DIGITS : digits;
        if (code == null || code.length() != d) {
            return false;
        }
        for (int i = 0; i < d; i++) {
            if (!Character.isDigit(code.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** Результат проверки: принят ли код и на каком шаге времени. */
    public static final class Result {
        public final boolean ok;
        public final long step;

        private Result(boolean ok, long step) {
            this.ok = ok;
            this.step = step;
        }

        /** Отказ: единый ответ без указания причины (не помогает подбору). */
        public static final Result FAIL = new Result(false, -1L);
    }

    /**
     * Источник кодов шага времени: позволяет проверять код, когда «сырого» секрета в памяти нет
     * (режим неэкспортируемого HMAC-ключа Android Keystore, см. {@code AdminTotpStore}).
     */
    public interface CodeSource {
        /** Код для указанного шага времени либо {@code null}, если вычислить нельзя. */
        String codeAt(long step);
    }

    /**
     * Проверяет код по источнику кодов (окно допуска + защита от повтора).
     *
     * @param lastAcceptedStep шаг, код которого уже принимался ({@code -1}, если не принимался)
     */
    public static Result verify(CodeSource source, String code, long timeSeconds, int stepSeconds,
                                int digits, int window, long lastAcceptedStep) {
        int d = digits <= 0 ? DIGITS : digits;
        if (source == null || !isCodeWellFormed(code, d)) {
            return Result.FAIL;
        }
        int w = Math.max(0, window);
        int step = stepSeconds <= 0 ? STEP_SECONDS : stepSeconds;
        long base = stepAt(timeSeconds, step);
        long matched = -1L;
        for (long offset = -w; offset <= w; offset++) {
            long candidateStep = base + offset;
            if (candidateStep <= lastAcceptedStep) {
                continue; // replay-guard: старый (или уже принятый) код не принимается
            }
            String candidateCode = source.codeAt(candidateStep);
            if (candidateCode != null && constantTimeEquals(candidateCode, code) && candidateStep > matched) {
                matched = candidateStep;
            }
        }
        return matched < 0 ? Result.FAIL : new Result(true, matched);
    }

    /**
     * Проверяет код с окном допуска по времени и защитой от повторного использования.
     *
     * @param lastAcceptedStep шаг, код которого уже принимался ({@code -1}, если не принимался)
     * @return {@link Result} с признаком успеха и (при успехе) шагом — его нужно сохранить
     */
    public static Result verify(final byte[] secret, String code, final long timeSeconds, final int stepSeconds,
                                final int digits, final Algorithm algorithm, int window, long lastAcceptedStep) {
        if (secret == null || secret.length == 0) {
            return Result.FAIL;
        }
        return verify(new CodeSource() {
            @Override
            public String codeAt(long step) {
                return code(secret, step * (stepSeconds <= 0 ? STEP_SECONDS : stepSeconds),
                        stepSeconds, digits, algorithm);
            }
        }, code, timeSeconds, stepSeconds, digits, window, lastAcceptedStep);
    }
    /**
     * URI для аутентификатора (формат Google Authenticator key URI):
     * {@code otpauth://totp/<label>?secret=…&issuer=…&algorithm=…&digits=…&period=…}.
     */
    public static String otpauthUri(String issuer, String account, String secretBase32,
                                    Algorithm algorithm, int digits, int stepSeconds) {
        String sIssuer = issuer == null ? "" : issuer.trim();
        String sAccount = account == null ? "" : account.trim();
        String label = sIssuer.isEmpty() ? sAccount : sIssuer + ":" + sAccount;
        Algorithm alg = algorithm == null ? Algorithm.SHA256 : algorithm;
        StringBuilder sb = new StringBuilder("otpauth://totp/");
        sb.append(urlEncode(label));
        sb.append("?secret=").append(normalizeSecret(secretBase32));
        if (!sIssuer.isEmpty()) {
            sb.append("&issuer=").append(urlEncode(sIssuer));
        }
        sb.append("&algorithm=").append(alg.otpauthName);
        sb.append("&digits=").append(digits <= 0 ? DIGITS : digits);
        sb.append("&period=").append(stepSeconds <= 0 ? STEP_SECONDS : stepSeconds);
        return sb.toString();
    }

    /** Нормализация кода восстановления: только буквы/цифры, верхний регистр. */
    public static String normalizeRecoveryCode(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.US);
    }

    /**
     * Проверяет код восстановления по сохранённому SHA-256-хешу (сравнение constant-time).
     * Ни секрет, ни код никогда не логируются.
     */
    public static boolean matchesRecoveryCode(String candidate, String storedSha256) {
        String normalized = normalizeRecoveryCode(candidate);
        if (normalized.isEmpty() || storedSha256 == null || storedSha256.trim().isEmpty()) {
            return false;
        }
        return constantTimeEquals(CryptoHelper.getSha256String(normalized), storedSha256.trim());
    }

    /** SHA-256-хеш нормализованного кода восстановления (для хранения, не для показа). */
    public static String recoveryCodeHash(String recoveryCode) {
        String normalized = normalizeRecoveryCode(recoveryCode);
        return normalized.isEmpty() ? "" : CryptoHelper.getSha256String(normalized);
    }

    // ------------------------------------------------------------------
    // Вспомогательное
    // ------------------------------------------------------------------

    /** 8-байтовый big-endian счётчик шагов (RFC 4226/6238). */
    private static byte[] counterBytes(long step) {
        byte[] bytes = new byte[8];
        long value = step;
        for (int i = 7; i >= 0; i--) {
            bytes[i] = (byte) (value & 0xFF);
            value >>= 8;
        }
        return bytes;
    }

    private static int powerOfTen(int digits) {
        int result = 1;
        for (int i = 0; i < digits; i++) {
            result *= 10;
        }
        return result;
    }

    private static String padLeft(int value, int digits) {
        String s = Integer.toString(value);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < digits; i++) {
            sb.append('0');
        }
        return sb.append(s).toString();
    }

    /** Сравнение строк за постоянное время (без раннего выхода). */
    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        byte[] x = a.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] y = b.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int diff = x.length ^ y.length;
        int n = Math.min(x.length, y.length);
        for (int i = 0; i < n; i++) {
            diff |= x[i] ^ y[i];
        }
        return diff == 0;
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }
}
