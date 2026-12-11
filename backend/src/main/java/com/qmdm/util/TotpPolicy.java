package com.qmdm.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Random;

/**
 * TOTP (RFC 6238) и коды восстановления — <b>чистая логика</b> (без Spring, БД и Android).
 *
 * <p><b>Единство с клиентом.</b> Параметры совпадают с клиентским {@code TotpPolicy} (этап 1):
 * SHA-256 по умолчанию (SHA-1 — опция совместимости), 6 цифр, шаг 30 с, окно ±1, replay-guard.
 * Серверная реализация проверяется <b>теми же векторами RFC 6238</b> ({@code TotpPolicyTest}).
 *
 * <p><b>Усечка HOTP — от ПОСЛЕДНЕГО байта хеша</b> ({@code hash[hash.length - 1]}): для SHA-1 это
 * индекс 19, для SHA-256 — 31. Ошибка «всегда hash[19]» даёт коды, которые отвергаются
 * (дефект прогона 2026-12-11) — поэтому индексация явная и покрыта векторами RFC.
 *
 * <p><b>Безопасность:</b> секреты и коды никогда не логируются; сравнение — constant-time.
 */
public final class TotpPolicy {

    /** Алгоритм HMAC-подписи. */
    public enum Algorithm {
        /** HMAC-SHA-1 — совместимость с аутентификаторами, понимающими только SHA-1. */
        SHA1("HmacSHA1", "SHA1", 20),
        /** HMAC-SHA-256 — по умолчанию (как у клиента). */
        SHA256("HmacSHA256", "SHA256", 32);

        public final String macAlgorithm;
        public final String otpauthName;
        public final int defaultSecretBytes;

        Algorithm(String macAlgorithm, String otpauthName, int defaultSecretBytes) {
            this.macAlgorithm = macAlgorithm;
            this.otpauthName = otpauthName;
            this.defaultSecretBytes = defaultSecretBytes;
        }

        /** Разбор имени (регистр/дефисы не важны); неизвестное → {@link #SHA256}. */
        public static Algorithm fromName(String name) {
            if (name == null) {
                return SHA256;
            }
            String n = name.trim().toUpperCase(Locale.US).replace("-", "");
            if ("SHA1".equals(n) || "SHA".equals(n)) {
                return SHA1;
            }
            return SHA256;
        }
    }

    /** Шаг времени, секунды (RFC 6238: 30). */
    public static final int STEP_SECONDS = 30;
    /** Количество цифр в коде (RFC 6238: 6). */
    public static final int DIGITS = 6;
    /** Окно допуска по времени: ±1 шаг (дрейф часов). */
    public static final int WINDOW_STEPS = 1;
    /** Длина кода восстановления панели (8 цифр — ADR-016 §6). */
    public static final int RECOVERY_LENGTH = 8;
    /** Количество одноразовых кодов восстановления. */
    public static final int RECOVERY_CODES = 8;

    private static final char[] B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();

    private TotpPolicy() {
        // утилитный класс
    }

    // ------------------------------------------------------------------ Base32 (RFC 4648)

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

    /** Нормализация Base32: верхний регистр, без пробелов/дефисов/padding. */
    public static String normalizeSecret(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[\\s=-]", "").toUpperCase(Locale.US);
    }

    /** Декодирует Base32; {@code null} — если строка некорректна. */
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
            int val = b32Value(s.charAt(i));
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
        return idx == out.length ? out : java.util.Arrays.copyOf(out, idx);
    }

    private static int b32Value(char c) {
        for (int i = 0; i < B32.length; i++) {
            if (B32[i] == c) {
                return i;
            }
        }
        return -1;
    }
    // ------------------------------------------------------------------ генерация секретов и кодов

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

    /** Генерирует код восстановления: {@value #RECOVERY_LENGTH} цифр без разделителей. */
    public static String generateRecoveryCode(Random random) {
        StringBuilder sb = new StringBuilder(RECOVERY_LENGTH);
        for (int i = 0; i < RECOVERY_LENGTH; i++) {
            sb.append((char) ('0' + random.nextInt(10)));
        }
        return sb.toString();
    }

    /** Форматирует код восстановления для показа: {@code XXXX-XXXX}. */
    public static String formatRecoveryCode(String digits) {
        String n = normalizeRecoveryCode(digits);
        if (n.length() != RECOVERY_LENGTH) {
            return n;
        }
        return n.substring(0, 4) + "-" + n.substring(4);
    }

    /** Нормализация кода восстановления: только цифры (дефисы/пробелы игнорируются). */
    public static String normalizeRecoveryCode(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[^0-9]", "");
    }

    /** SHA-256-хеш (hex) нормализованного кода восстановления — для хранения. */
    public static String recoveryCodeHash(String recoveryCode) {
        String normalized = normalizeRecoveryCode(recoveryCode);
        return normalized.length() != RECOVERY_LENGTH ? "" : sha256Hex(normalized);
    }

    /** Проверка кода восстановления по сохранённому хешу (constant-time). */
    public static boolean matchesRecoveryCode(String candidate, String storedHexHash) {
        String normalized = normalizeRecoveryCode(candidate);
        if (normalized.length() != RECOVERY_LENGTH || storedHexHash == null || storedHexHash.isBlank()) {
            return false;
        }
        return constantTimeEquals(sha256Hex(normalized), storedHexHash.trim());
    }

    // ------------------------------------------------------------------ ядро RFC 6238

    /** Номер шага времени для момента {@code timeSeconds}. */
    public static long stepAt(long timeSeconds, int stepSeconds) {
        int step = stepSeconds <= 0 ? STEP_SECONDS : stepSeconds;
        return Math.floorDiv(timeSeconds, step);
    }

    /** Перевод epoch-миллисекунд в epoch-секунды (арифметика TOTP — в секундах). */
    public static long secondsOfMillis(long epochMillis) {
        return Math.floorDiv(epochMillis, 1000L);
    }

    /** Код для байтового секрета (векторы RFC задают секрет байтами). */
    public static String code(byte[] secret, long timeSeconds, int stepSeconds, int digits, Algorithm algorithm) {
        if (secret == null || secret.length == 0) {
            return null;
        }
        Algorithm alg = algorithm == null ? Algorithm.SHA256 : algorithm;
        byte[] hash = hmac(alg.macAlgorithm, secret, counterBytes(stepAt(timeSeconds, stepSeconds)));
        if (hash == null) {
            return null;
        }
        return codeAtHash(hash, digits);
    }

    /** Код для Base32-секрета. */
    public static String code(String secretBase32, long timeSeconds, int stepSeconds, int digits, Algorithm algorithm) {
        return code(base32Decode(secretBase32), timeSeconds, stepSeconds, digits, algorithm);
    }

    /** Код из готового HMAC (динамическая усечка HOTP). */
    public static String codeAtHash(byte[] hash, int digits) {
        int d = digits <= 0 ? DIGITS : digits;
        if (hash == null || hash.length == 0) {
            return null;
        }
        // RFC 4226: offset — младшие 4 бита ПОСЛЕДНЕГО байта хеша (SHA-1 → 19, SHA-256 → 31).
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

    /** Формат кода: ровно {@code digits} цифр. */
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
    /** Результат проверки кода. */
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

    /** Источник кодов шага времени (позволяет проверять код, не имея секрета в памяти). */
    public interface CodeSource {
        /** Код для указанного шага времени либо {@code null}. */
        String codeAt(long step);
    }

    /**
     * Проверяет код: окно допуска ±{@code window} шагов + защита от повтора.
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
            long candidate = base + offset;
            if (candidate <= lastAcceptedStep) {
                continue; // replay-guard: уже принятый (или более старый) код не принимается
            }
            String candidateCode = source.codeAt(candidate);
            if (candidateCode != null && constantTimeEquals(candidateCode, code) && candidate > matched) {
                matched = candidate;
            }
        }
        return matched < 0 ? Result.FAIL : new Result(true, matched);
    }

    /** Проверка кода по байтовому секрету. */
    public static Result verify(final byte[] secret, String code, final long timeSeconds, final int stepSeconds,
                                final int digits, final Algorithm algorithm, int window, long lastAcceptedStep) {
        if (secret == null || secret.length == 0) {
            return Result.FAIL;
        }
        return verify(step -> code(secret, step * (stepSeconds <= 0 ? STEP_SECONDS : stepSeconds),
                stepSeconds, digits, algorithm), code, timeSeconds, stepSeconds, digits, window, lastAcceptedStep);
    }

    /** URI для аутентификатора (Google Authenticator key URI / {@code otpauth://}). */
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

    // ------------------------------------------------------------------ вспомогательное

    /** SHA-256 (hex, нижний регистр) — хеши кодов восстановления и токенов. */
    public static String sha256Hex(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** HMAC по алгоритму ({@code HmacSHA1}/{@code HmacSHA256}); {@code null} — при сбое. */
    public static byte[] hmac(String algorithm, byte[] key, byte[] data) {
        if (algorithm == null || key == null || data == null) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(key, algorithm));
            return mac.doFinal(data);
        } catch (Exception e) {
            return null;
        }
    }

    /** Сравнение строк за постоянное время (без раннего выхода). */
    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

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

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}

