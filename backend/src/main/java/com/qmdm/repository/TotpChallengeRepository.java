package com.qmdm.repository;

import com.qmdm.model.TotpChallenge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Доступ к короткоживущим токенам второго фактора (challenge/setup).
 *
 * <p>Поиск — по SHA-256-хешу (как у refresh-токенов): секрет момента в БД не хранится,
 * а сравнение не зависит от префикса предъявленного значения.
 */
@Repository
public interface TotpChallengeRepository extends JpaRepository<TotpChallenge, String> {

    Optional<TotpChallenge> findByTokenHash(String tokenHash);

    /** Удаление всех токенов пользователя заданного назначения (перевыпуск setup-токена). */
    @Modifying
    @Query("delete from TotpChallenge c where c.userId = :userId and c.purpose = :purpose")
    int deleteByUserAndPurpose(@Param("userId") String userId, @Param("purpose") String purpose);

    /** Ретеншен: удаление просроченных токенов (джоб {@code TotpChallengeCleanupJob}). */
    @Modifying
    @Query("delete from TotpChallenge c where c.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff);
}
