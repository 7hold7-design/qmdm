package com.qmdm.service.totp;

import com.qmdm.model.TotpChallenge;
import com.qmdm.repository.TotpChallengeRepository;
import com.qmdm.util.TotpPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Короткоживущие challenge/setup-токены второго фактора панели.
 *
 * <p><b>Свойства</b> (паттерн {@code RefreshTokenService}, {@code 04 §5.6}): случайность —
 * только {@link SecureRandom} (32 байта → 43 символа Base64url); в БД — <b>только SHA-256</b>;
 * одноразовость ({@code used_at}); срок жизни (LOGIN 5 мин, SETUP 10 мин); счётчик попыток
 * ({@value #MAX_ATTEMPTS}) — при исчерпании токен уничтожается; токен никогда не логируется.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TotpChallengeService {

    /** Максимум неверных кодов на один challenge (перебор исключён). */
    public static final int MAX_ATTEMPTS = 5;

    private static final int TOKEN_BYTES = 32;

    /** TTL challenge второго шага входа (мс). */
    @Value("${qmdm.security.totp.challenge-ttl-ms:300000}")
    private long loginTtlMs;

    /** TTL setup-токена привязки (мс) — 10 минут (решение владельца). */
    @Value("${qmdm.security.totp.setup-ttl-ms:600000}")
    private long setupTtlMs;

    private final TotpChallengeRepository repository;
    private final SecureRandom secureRandom = new SecureRandom();

    /** Выданный токен: «сырое» значение (уходит клиенту) + момент истечения (epoch ms). */
    public record Issued(String rawToken, long expiresAtMs) {
    }

    /** Причина отказа при проверке токена. */
    public enum Failure {
        /** Токен неизвестен/истёк/использован — нужен новый вход. */
        GONE,
        /** Попытки исчерпаны. */
        TOO_MANY
    }

    /**
     * Ошибка проверки токена. Наследует {@link ResponseStatusException}, поэтому
     * {@code GlobalExceptionHandler} отдаёт корректный код ({@code 410}/{@code 429})
     * с форматом панели {@code {"message","status"}} без дополнительной обработки.
     */
    public static class ChallengeException extends ResponseStatusException {
        private final Failure failure;

        public ChallengeException(Failure failure, String message) {
            super(failure == Failure.TOO_MANY ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.GONE, message);
            this.failure = failure;
        }

        public Failure getFailure() {
            return failure;
        }
    }

    /** Выдаёт challenge второго шага входа. */
    @Transactional
    public Issued issueLogin(String userId) {
        return issue(userId, TotpChallenge.PURPOSE_LOGIN, loginTtlMs);
    }

    /** Выдаёт setup-токен привязки/перепривязки; старые setup-токены пользователя удаляются. */
    @Transactional
    public Issued issueSetup(String userId) {
        repository.deleteByUserAndPurpose(userId, TotpChallenge.PURPOSE_SETUP);
        return issue(userId, TotpChallenge.PURPOSE_SETUP, setupTtlMs);
    }
    /**
     * Проверяет токен: существование по хешу, назначение, срок, одноразовость, попытки.
     *
     * @param purpose ожидаемое назначение ({@link TotpChallenge#PURPOSE_LOGIN}/{@code SETUP})
     * @throws ChallengeException {@link Failure#GONE} — токен недействителен; {@link Failure#TOO_MANY} — попытки исчерпаны
     */
    @Transactional
    public TotpChallenge validate(String rawToken, String purpose) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ChallengeException(Failure.GONE, "Требуется повторный вход");
        }
        Optional<TotpChallenge> found = repository.findByTokenHash(TotpPolicy.sha256Hex(rawToken));
        if (found.isEmpty()) {
            throw new ChallengeException(Failure.GONE, "Требуется повторный вход");
        }
        TotpChallenge challenge = found.get();
        LocalDateTime now = LocalDateTime.now();
        if (!purpose.equals(challenge.getPurpose()) || challenge.getUsedAt() != null
                || challenge.getExpiresAt() == null || !challenge.getExpiresAt().isAfter(now)) {
            throw new ChallengeException(Failure.GONE, "Требуется повторный вход");
        }
        if (challenge.getAttempts() >= MAX_ATTEMPTS) {
            repository.delete(challenge);
            throw new ChallengeException(Failure.TOO_MANY, "Слишком много неверных кодов — войдите заново");
        }
        return challenge;
    }

    /** Неудачная попытка: увеличивает счётчик; при исчерпании — удаляет токен. */
    @Transactional
    public int registerFailure(TotpChallenge challenge) {
        int attempts = challenge.getAttempts() + 1;
        if (attempts >= MAX_ATTEMPTS) {
            repository.delete(challenge);
            return attempts;
        }
        challenge.setAttempts(attempts);
        repository.save(challenge);
        return attempts;
    }

    /** Успешная проверка: помечает токен использованным (одноразовость). */
    @Transactional
    public void consume(TotpChallenge challenge) {
        challenge.setUsedAt(LocalDateTime.now());
        repository.save(challenge);
    }

    /** Ретеншен: удаление просроченных токенов (вызывается джобом). */
    @Transactional
    public int deleteExpired(LocalDateTime cutoff) {
        return repository.deleteExpiredBefore(cutoff);
    }

    private Issued issue(String userId, String purpose, long ttlMs) {
        String raw = randomToken();
        long ttl = ttlMs > 0 ? ttlMs : 300_000L;
        LocalDateTime now = LocalDateTime.now();

        TotpChallenge entity = new TotpChallenge();
        entity.setId(UUID.randomUUID().toString());
        entity.setUserId(userId);
        entity.setTokenHash(TotpPolicy.sha256Hex(raw));
        entity.setPurpose(purpose);
        entity.setAttempts(0);
        entity.setCreatedAt(now);
        entity.setExpiresAt(now.plusNanos(ttl * 1_000_000L));
        repository.save(entity);

        log.debug("TOTP challenge issued: purpose={} ttlMs={}", purpose, ttl);
        return new Issued(raw, System.currentTimeMillis() + ttl);
    }

    private String randomToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Исключение «нет ключа шифрования» — единая точка для контроллера (fail-closed). */
    public static ResponseStatusException encryptionUnavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Второй фактор недоступен: не настроен ключ шифрования (QMDM_TOTP_ENC_KEY)");
    }
}
