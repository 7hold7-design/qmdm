package com.qmdm.service.auth;

import com.qmdm.model.RefreshToken;
import com.qmdm.repository.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Тесты {@link RefreshTokenService} — ядро безопасности продления сессии.
 *
 * <p><b>Что фиксируется:</b> случайность токена, хранение только SHA-256, ротация,
 * отзыв, <b>детект повторного использования</b> (отзыв всей цепочки) и истечение срока.
 * Репозиторий замокан (Mockito), но ведёт себя как in-memory хранилище.
 */
class RefreshTokenServiceTest {

    private final List<RefreshToken> store = new ArrayList<>();
    private final AtomicLong seq = new AtomicLong();
    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        store.clear();
        seq.set(0);
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);

        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(seq.incrementAndGet());
                store.add(t);
            }
            return t;
        });
        when(repo.findByTokenHash(anyString())).thenAnswer(inv -> {
            String h = inv.getArgument(0);
            return store.stream().filter(t -> h.equals(t.getTokenHash())).findFirst();
        });
        when(repo.revokeAllForUser(anyString(), any(LocalDateTime.class))).thenAnswer(inv -> {
            String userId = inv.getArgument(0);
            LocalDateTime now = inv.getArgument(1);
            int n = 0;
            for (RefreshToken t : store) {
                if (userId.equals(t.getUserId()) && t.getRevokedAt() == null) {
                    t.setRevokedAt(now);
                    n++;
                }
            }
            return n;
        });

        service = new RefreshTokenService(repo);
        ReflectionTestUtils.setField(service, "refreshExpirationMs", 2_592_000_000L);
    }

    private RefreshToken row(String rawToken) {
        return store.stream().filter(t -> service.hash(rawToken).equals(t.getTokenHash()))
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("Токен случаен: в БД только SHA-256 (сырого токена в хранилище нет)")
    void storesOnlyHash() {
        var issued = service.issue("user-1");
        assertNotEquals(issued.rawToken(), store.get(0).getTokenHash());
        assertEquals(64, store.get(0).getTokenHash().length(), "хеш SHA-256 = 64 hex-символа");
        assertEquals(service.hash(issued.rawToken()), store.get(0).getTokenHash());
    }

    @Test
    @DisplayName("Ротация: старая запись отозвана и ссылается на замену, выдаётся новый токен")
    void rotationRevokesOld() {
        var first = service.issue("user-1");
        var rotation = service.rotate(first.rawToken());

        assertNotEquals(first.rawToken(), rotation.rawToken());
        RefreshToken old = row(first.rawToken());
        assertTrue(old.getRevokedAt() != null, "старый токен должен быть отозван");
        assertTrue(old.getReplacedById() != null, "старый токен должен ссылаться на замену");
        assertEquals("user-1", rotation.userId());
    }

    @Test
    @DisplayName("Повторное использование отозванного токена — отзыв ВСЕЙ цепочки пользователя")
    void reuseRevokesWholeChain() {
        var first = service.issue("user-1");
        var second = service.rotate(first.rawToken()); // first отозван, выдан second

        assertThrows(RefreshTokenService.InvalidRefreshTokenException.class,
                () -> service.rotate(first.rawToken()), "повторное использование должно отклоняться");

        assertTrue(row(second.rawToken()).getRevokedAt() != null,
                "при инциденте отзывается вся цепочка (защита от кражи токена)");
    }

    @Test
    @DisplayName("Detect повторного использования: исключение несёт признак reuse и userId")
    void reuseExceptionCarriesFlags() {
        var first = service.issue("user-42");
        service.rotate(first.rawToken());

        var ex = assertThrows(RefreshTokenService.InvalidRefreshTokenException.class,
                () -> service.rotate(first.rawToken()));
        assertTrue(ex.isReuse());
        assertEquals("user-42", ex.getUserId());
    }

    @Test
    @DisplayName("Неизвестный/пустой токен → ошибка, без побочных эффектов")
    void unknownTokenRejected() {
        assertThrows(RefreshTokenService.InvalidRefreshTokenException.class,
                () -> service.rotate("not-a-real-token"));
        assertThrows(RefreshTokenService.InvalidRefreshTokenException.class,
                () -> service.rotate(""));
        assertThrows(RefreshTokenService.InvalidRefreshTokenException.class,
                () -> service.rotate(null));
    }

    @Test
    @DisplayName("Просроченный токен не продлевается")
    void expiredTokenRejected() {
        var issued = service.issue("user-1");
        row(issued.rawToken()).setExpiresAt(LocalDateTime.now().minusMinutes(1));

        assertThrows(RefreshTokenService.InvalidRefreshTokenException.class,
                () -> service.rotate(issued.rawToken()));
    }

    @Test
    @DisplayName("Отзыв (logout) идемпотентен; неизвестный токен — тихо null")
    void revokeIsIdempotent() {
        var issued = service.issue("user-1");
        assertEquals("user-1", service.revoke(issued.rawToken()));
        assertFalse(row(issued.rawToken()).isUsable());

        // Повторный отзыв не падает и не меняет состояние.
        service.revoke(issued.rawToken());
        assertFalse(row(issued.rawToken()).isUsable());
        assertEquals(null, service.revoke("unknown"));
        assertEquals(null, service.revoke(null));
    }

    @Test
    @DisplayName("Две выдачи дают разные токены (SecureRandom, не детерминизм)")
    void tokensAreUnique() {
        var a = service.issue("user-1");
        var b = service.issue("user-1");
        assertNotEquals(a.rawToken(), b.rawToken());
    }
}
