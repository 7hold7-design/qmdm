package com.qmdm.service.artifact;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Одноразовые токены выгрузки артефактов (B3).
 *
 * <p><b>Зачем токен вообще нужен.</b> Канал выгрузки — бинарный, а HMAC-фильтр контура
 * устройств читает тело как UTF-8-строку, чтобы построить каноническую строку подписи:
 * бинарный PNG через него не пройдёт. Поэтому выгрузка авторизуется не подписью, а
 * одноразовым токеном, который выдаётся устройству после проверки подписи на шаге
 * {@code declare}.
 *
 * <p><b>Свойства токена</b> ({@code 04-security-mdm.md} §5, §6):
 * <ul>
 *   <li>случайность — только {@link SecureRandom} (не {@code Random}, не время);</li>
 *   <li>в БД хранится <b>только SHA-256</b> токена — таблица не должна становиться
 *       архивой ключей;</li>
 *   <li>сравнение — constant-time ({@link MessageDigest#isEqual}), чтобы исключить
 *       timing-атаку на подбор токена;</li>
 *   <li>токен одноразовый и с ограниченным сроком жизни; он не логируется.</li>
 * </ul>
 */
@Slf4j
@Service
public class ArtifactUploadTokenService {

    /** 32 байта энтропии → 43 символа Base64url (как у тикета SSE). */
    private static final int TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();

    /** Время жизни токена (мс). По умолчанию 5 минут: выгрузка начинается сразу. */
    @Value("${qmdm.artifacts.upload-token-ttl-ms:300000}")
    private long tokenTtlMs;

    /** Новый одноразовый токен (Base64url без padding — безопасен в пути URL). */
    public String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 токена в hex — именно это значение сохраняется в БД. */
    public String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 обязателен для JVM; недостижимо, но падать молча нельзя.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /**
     * Сверяет предъявленный токен с сохранённым хешем. Сравнение constant-time:
     * обычное {@code String.equals} раскрывает длину совпавшего префикса.
     */
    public boolean matches(String presentedToken, String storedHash) {
        if (presentedToken == null || storedHash == null) {
            return false;
        }
        byte[] computed = hash(presentedToken).getBytes(StandardCharsets.UTF_8);
        byte[] stored = storedHash.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(computed, stored);
    }

    /** Срок жизни токена в миллисекундах (для ответа устройству). */
    public long ttlMs() {
        return tokenTtlMs;
    }
}
