package com.qmdm.service.remote;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Одноразовые токены подключения к сессии удалённого управления (G10).
 *
 * <p><b>Зачем токен, а не подпись.</b> Канал соединения — WebSocket с бинарными кадрами
 * (JPEG). Каноническая строка HMAC-подписи контура устройств строится по телу запроса как
 * UTF-8-строке, поэтому держать живой поток кадров на подписанном REST-контуре нельзя.
 * Соединение авторизуется одноразовым токеном, который выдаётся <b>после</b> проверки
 * подписи на шаге заявки — та же схема, что у выгрузки артефактов
 * ({@code ArtifactUploadTokenService}, B3).
 *
 * <p><b>Свойства токена</b> ({@code 04-security-mdm.md} §5, §6):
 * <ul>
 *   <li>случайность — только {@link SecureRandom} (не {@code Random}, не время);</li>
 *   <li>в БД хранится <b>только SHA-256</b> — таблица не должна становиться архивом ключей;</li>
 *   <li>сравнение — constant-time ({@link MessageDigest#isEqual}), иначе токен подбирался бы
 *       по времени ответа;</li>
 *   <li>токен одноразовый, привязан к устройству и ограничен по времени; не логируется.</li>
 * </ul>
 */
@Slf4j
@Service
public class RemoteSessionTokenService {

    /** 32 байта энтропии → 43 символа Base64url (как у тикета SSE и токена артефакта). */
    private static final int TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();

    /** Новый одноразовый токен (Base64url без padding — безопасен в query-строке). */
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
     * Сверяет предъявленный токен с сохранённым хешем. Сравнение constant-time: обычное
     * {@code String.equals} раскрывает длину совпавшего префикса — для секрета это
     * timing-атака ({@code 04-security-mdm.md} §5.4).
     */
    public boolean matches(String presentedToken, String storedHash) {
        if (presentedToken == null || storedHash == null) {
            return false;
        }
        byte[] computed = hash(presentedToken).getBytes(StandardCharsets.UTF_8);
        byte[] stored = storedHash.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(computed, stored);
    }
}
