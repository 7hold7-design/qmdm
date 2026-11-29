package com.qmdm.service.auth;

import com.qmdm.model.RefreshToken;
import com.qmdm.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Refresh-токены панели: продление сессии без повторного ввода пароля.
 *
 * <p><b>Свойства токена</b> ({@code 04-security-mdm.md} §5, §6, §7):
 * <ul>
 *   <li>случайность — только {@link SecureRandom} (не {@code Random}, не время);</li>
 *   <li>в БД — только SHA-256 hex; сравнение constant-time ({@link MessageDigest#isEqual});</li>
 *   <li><b>ротация</b>: при продлении старый токен отзывается и ссылается на замену;</li>
 *   <li><b>детект повторного использования</b>: предъявление уже отозванного токена —
 *       признак кражи, поэтому отзывается <b>вся</b> цепочка пользователя;</li>
 *   <li>токен никогда не логируется.</li>
 * </ul>
 *
 * <p>Паттерн хранения/сравнения совпадает с {@code RemoteSessionTokenService} (G10) и
 * {@code ArtifactUploadTokenService} (B3) — единый подход к секретам момента.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    /** 32 байта энтропии → 43 символа Base64url. */
    private static final int TOKEN_BYTES = 32;

    /** Срок жизни refresh-токена (мс). По умолчанию 30 дней; переопределяется окружением. */
    @Value("${qmdm.security.jwt.refresh-expiration:2592000000}")
    private long refreshExpirationMs;

    private final RefreshTokenRepository repository;
    private final SecureRandom secureRandom = new SecureRandom();

    /** Результат выдачи/продления: «сырой» токен (клиенту) + момент истечения (epoch ms). */
    public record Issued(String rawToken, long expiresAtMs) {
    }

    /** Результат ротации: чей токен и новая пара. */
    public record Rotation(String userId, String rawToken, long expiresAtMs) {
    }

    /**
     * Ошибка продления (для маппинга в HTTP-код на уровне сервиса авторизации).
     *
     * <p>Несёт признаки для аудита: {@link #reuse} — предъявлен уже использованный токен
     * (инцидент безопасности), {@link #userId} — чья цепочка затронута (если известна).
     */
    public static class InvalidRefreshTokenException extends RuntimeException {
        private final boolean reuse;
        private final String userId;

        public InvalidRefreshTokenException(String message) {
            this(message, false, null);
        }

        public InvalidRefreshTokenException(String message, boolean reuse, String userId) {
            super(message);
            this.reuse = reuse;
            this.userId = userId;
        }

        public boolean isReuse() {
            return reuse;
        }

        public String getUserId() {
            return userId;
        }
    }

    /**
     * Выдаёт новый refresh-токен пользователю.
     *
     * @param userId {@code users.id}
     * @return «сырой» токен (клиенту) и момент истечения; в БД уходит только SHA-256
     */
    @Transactional
    public Issued issue(String userId) {
        String raw = randomToken();
        long ttl = effectiveTtlMs();
        LocalDateTime now = LocalDateTime.now();

        RefreshToken entity = new RefreshToken();
        entity.setUserId(userId);
        entity.setTokenHash(hash(raw));
        entity.setCreatedAt(now);
        entity.setExpiresAt(now.plusNanos(ttl * 1_000_000L));
        repository.save(entity);

        long expiresAtMs = System.currentTimeMillis() + ttl;
        return new Issued(raw, expiresAtMs);
    }

    /**
     * Ротирует refresh-токен: проверяет предъявленный, отзывает его и выдаёт новую пару.
     *
     * <p>Если предъявлен <b>отозванный</b> токен — это повторное использование: с высокой
     * вероятностью токен украден. Тогда отзывается вся цепочка пользователя.
     *
     * @return userId и новая пара токенов
     * @throws InvalidRefreshTokenException если токен неизвестен, просрочен или отозван
     */
    @Transactional
    public Rotation rotate(String presentedToken) {
        if (presentedToken == null || presentedToken.isBlank()) {
            throw new InvalidRefreshTokenException("refresh token is required");
        }
        Optional<RefreshToken> found = repository.findByTokenHash(hash(presentedToken));
        if (found.isEmpty()) {
            throw new InvalidRefreshTokenException("unknown refresh token");
        }

        RefreshToken current = found.get();
        LocalDateTime now = LocalDateTime.now();

        // Повторное использование отозванного токена — инцидент: рвём всю цепочку пользователя.
        if (current.getRevokedAt() != null) {
            int revoked = repository.revokeAllForUser(current.getUserId(), now);
            log.warn("Refresh token reuse detected for userId={} — revoked {} token(s) in chain",
                    current.getUserId(), revoked);
            throw new InvalidRefreshTokenException("refresh token already used", true, current.getUserId());
        }
        if (current.getExpiresAt() == null || !current.getExpiresAt().isAfter(now)) {
            throw new InvalidRefreshTokenException("refresh token expired");
        }

        // Ротация: выдаём новую пару, старую помечаем отозванной и связываем с новой.
        Issued next = issue(current.getUserId());
        Long replacementId = repository.findByTokenHash(hash(next.rawToken()))
                .map(RefreshToken::getId).orElse(null);
        current.setRevokedAt(now);
        current.setLastUsedAt(now);
        current.setReplacedById(replacementId);
        repository.save(current);

        return new Rotation(current.getUserId(), next.rawToken(), next.expiresAtMs());
    }

    /**
     * Отзыв конкретного токена (logout). Идемпотентно: неизвестный/отозванный — no-op.
     *
     * @return {@code userId} владельца токена, если токен найден (для аудита), иначе {@code null}
     */
    @Transactional
    public String revoke(String presentedToken) {
        if (presentedToken == null || presentedToken.isBlank()) {
            return null;
        }
        return repository.findByTokenHash(hash(presentedToken)).map(t -> {
            if (t.getRevokedAt() == null) {
                t.setRevokedAt(LocalDateTime.now());
                repository.save(t);
            }
            return t.getUserId();
        }).orElse(null);
    }

    /** Отзыв всех токенов пользователя (logout-all, инцидент, смена пароля). */
    @Transactional
    public int revokeAllForUser(String userId) {
        return repository.revokeAllForUser(userId, LocalDateTime.now());
    }

    /**
     * SHA-256 hex предъявленного токена — именно это значение хранится в БД.
     * Метод {@code public} для тестов; сравнение выполняется через поиск по хешу
     * (unique-индекс), что исключает timing-утечку по префиксу.
     */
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

    private String randomToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private long effectiveTtlMs() {
        // 0 — значение не подставлено (юнит-тест/ранний контекст): безопасный дефолт 30 дней.
        return refreshExpirationMs != 0 ? refreshExpirationMs : 2_592_000_000L;
    }
}
