package com.qmdm.repository;

import com.qmdm.model.RemoteSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Сессии удалённого управления (G10).
 */
@Repository
public interface RemoteSessionRepository extends JpaRepository<RemoteSession, Long> {

    /** История сессий устройства (новейшие первыми) — вкладка «Удалённое управление». */
    List<RemoteSession> findByDeviceIdOrderByCreatedAtDesc(String deviceId);

    /**
     * Поиск по хешу токена сессии. Хеш ищется в БД (индекс), но итоговое сравнение
     * всё равно выполняется constant-time в сервисе: индекс ускоряет поиск, но не
     * заменяет защиту от timing-атак ({@code 04-security-mdm.md} §5.4).
     */
    Optional<RemoteSession> findByTokenHash(String tokenHash);

    /**
     * Активные сессии устройства. Нужны, чтобы <b>не допустить вторую одновременную
     * сессию</b>: два администратора, смотрящие один экран и одновременно жмущие кнопки,
     * дают неуправляемое поведение, а «кто это сделал» по журналу не разобрать.
     */
    List<RemoteSession> findByDeviceIdAndStatusIn(String deviceId, Collection<String> statuses);

    /** Все незакрытые сессии — для watchdog/ретеншена (страховка от «вечных» сессий). */
    List<RemoteSession> findByStatusIn(Collection<String> statuses);

    /** Незакрытые сессии старше порога: их добивает job (TTL/watchdog). */
    List<RemoteSession> findByStatusInAndCreatedAtBefore(Collection<String> statuses,
                                                        LocalDateTime cutoff);

    /** Что можно удалить ретеншеном: только ЗАКРЫТЫЕ сессии (история, не текущая работа). */
    List<RemoteSession> findByStatusAndCreatedAtBefore(String status, LocalDateTime cutoff);

    /** Каскад при удалении устройства: без устройства сессии недостижимы и бессмысленны. */
    @Modifying
    @Transactional
    @Query("DELETE FROM RemoteSession s WHERE s.deviceId = :deviceId")
    int deleteByDeviceId(@Param("deviceId") String deviceId);
}
