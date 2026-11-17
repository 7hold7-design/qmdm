package com.qmdm.service.artifact;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты сервиса одноразовых токенов выгрузки (B3).
 *
 * <p><b>Почему это критично.</b> Токен — единственная авторизация на канале приёма
 * содержимого артефакта (там нет HMAC-подписи: тело бинарное). Значит, важны три
 * свойства: случайность (не угадать), хранение только хеша (таблица не архив ключей) и
 * constant-time сравнение (не подобрать по времени ответа) — {@code 04-security-mdm.md} §5.4, §5.6.
 */
class ArtifactUploadTokenServiceTest {

    private ArtifactUploadTokenService service;

    @BeforeEach
    void setUp() {
        service = new ArtifactUploadTokenService();
        ReflectionTestUtils.setField(service, "tokenTtlMs", 300_000L);
    }

    @Test
    @DisplayName("Токены случайны и не повторяются")
    void tokensAreRandom() {
        String first = service.generateToken();
        String second = service.generateToken();

        assertNotEquals(first, second);
        // 32 байта → 43 символа Base64url без padding (как у тикета SSE).
        assertEquals(43, first.length());
        assertTrue(first.matches("[A-Za-z0-9_-]+"), "токен должен быть безопасен в пути URL");
    }

    @Test
    @DisplayName("В БД попадает SHA-256 токена, а не сам токен")
    void hashIsNotTheToken() {
        String token = service.generateToken();
        String hash = service.hash(token);

        assertEquals(64, hash.length(), "SHA-256 в hex — 64 символа");
        assertNotEquals(token, hash);
        assertFalse(hash.contains(token));
        // Хеш идемпотентен: повторный вызов даёт то же значение (иначе сверка не сработала бы).
        assertEquals(hash, service.hash(token));
    }

    @Test
    @DisplayName("Сверка: верный токен совпадает, неверный — нет")
    void matchesOnlyExactToken() {
        String token = service.generateToken();
        String storedHash = service.hash(token);

        assertTrue(service.matches(token, storedHash));
        assertFalse(service.matches(service.generateToken(), storedHash));
        assertFalse(service.matches(token + "x", storedHash));
        assertFalse(service.matches(token.toUpperCase(), storedHash));
    }

    @Test
    @DisplayName("null-значения не приводят к исключению и не считаются совпадением")
    void matchesIsNullSafe() {
        assertFalse(service.matches(null, "hash"));
        assertFalse(service.matches("token", null));
        assertFalse(service.matches(null, null));
    }

    @Test
    @DisplayName("TTL отдаётся как есть (для ответа устройству)")
    void exposesTtl() {
        assertEquals(300_000L, service.ttlMs());
    }
}
