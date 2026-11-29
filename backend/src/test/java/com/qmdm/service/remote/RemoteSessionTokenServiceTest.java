package com.qmdm.service.remote;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты одноразовых токенов сессии (G10).
 *
 * <p><b>Что проверяется.</b> Свойства, от которых зависит безопасность
 * ({@code 04-security-mdm.md} §5):
 * <ul>
 *   <li>случайность (нет повторов) — иначе токен предсказуем;</li>
 *   <li>в БД хранится именно хеш, а не сам токен;</li>
 *   <li>сверка constant-time и корректно отвергает чужой/пустой токен.</li>
 * </ul>
 */
class RemoteSessionTokenServiceTest {

    private final RemoteSessionTokenService service = new RemoteSessionTokenService();

    @Test
    @DisplayName("Токены не повторяются: 500 генераций — 500 уникальных")
    void tokensAreUnique() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 500; i++) {
            tokens.add(service.generateToken());
        }
        assertEquals(500, tokens.size(), "Повтор токена означал бы предсказуемость секрета");
    }

    @Test
    @DisplayName("Токен URL-безопасен и достаточно длинный (32 байта энтропии → 43 символа)")
    void tokenIsUrlSafeAndLong() {
        String token = service.generateToken();
        assertEquals(43, token.length());
        assertTrue(token.matches("[A-Za-z0-9_-]+"),
                "Токен идёт в query-строку — в нём не должно быть +/= и прочих спецсимволов");
    }

    @Test
    @DisplayName("В БД сохраняется хеш, а не токен")
    void hashIsNotTheToken() {
        String token = service.generateToken();
        String hash = service.hash(token);
        assertNotEquals(token, hash);
        assertEquals(64, hash.length(), "SHA-256 в hex — 64 символа");
        assertTrue(hash.matches("[0-9a-f]{64}"));
    }

    @Test
    @DisplayName("Верный токен совпадает со своим хешем")
    void correctTokenMatches() {
        String token = service.generateToken();
        assertTrue(service.matches(token, service.hash(token)));
    }

    @Test
    @DisplayName("Чужой токен не совпадает с хешем")
    void foreignTokenDoesNotMatch() {
        String real = service.generateToken();
        String attacker = service.generateToken();
        assertFalse(service.matches(attacker, service.hash(real)));
    }

    @Test
    @DisplayName("Пустые значения не проходят проверку (нет NullPointerException)")
    void nullAndBlankAreRejected() {
        String hash = service.hash(service.generateToken());
        assertFalse(service.matches(null, hash));
        assertFalse(service.matches(service.generateToken(), null));
        assertFalse(service.matches(null, null));
    }

    @Test
    @DisplayName("Хеш детерминирован: один токен — один хеш (иначе сверка была бы невозможна)")
    void hashIsDeterministic() {
        String token = service.generateToken();
        assertEquals(service.hash(token), service.hash(token));
    }
}
