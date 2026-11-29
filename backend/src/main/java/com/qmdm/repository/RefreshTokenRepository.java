package com.qmdm.repository;

import com.qmdm.model.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Доступ к refresh-токенам панели ({@code refresh_tokens}, миграция V35).
 */
@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /** Поиск по SHA-256 hex предъявленного токена (unique-индекс). */
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Отзыв всех действующих токенов пользователя (logout-all, инцидент повторного
     * использования, смена ролей/пароля).
     */
    @Modifying
    @Transactional
    @Query("update RefreshToken t set t.revokedAt = :now "
            + "where t.userId = :userId and t.revokedAt is null")
    int revokeAllForUser(@Param("userId") String userId, @Param("now") LocalDateTime now);

    /**
     * Ретеншен: удаление записей, которые уже не могут быть использованы
     * (отозванные или просроченные раньше {@code cutoff}).
     */
    @Modifying
    @Transactional
    @Query("delete from RefreshToken t "
            + "where (t.revokedAt is not null and t.revokedAt < :cutoff) "
            + "   or (t.expiresAt < :cutoff)")
    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff);
}
