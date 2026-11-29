package com.qmdm.repository;

import com.qmdm.model.PushHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

public interface PushHistoryRepository
        extends JpaRepository<PushHistory, Long>,
                JpaSpecificationExecutor<PushHistory> {

    /**
     * Ретеншен истории push-сообщений: удаление записей, созданных раньше {@code cutoff}.
     *
     * <p>Колонка {@code created_at} — {@code TIMESTAMP} ({@link LocalDateTime}, «стенное»
     * время сервера), поэтому cutoff того же типа (в отличие от {@code audit_log} с
     * {@code TIMESTAMPTZ}). {@code @Transactional} — джоб работает вне HTTP-запроса.
     */
    @Modifying
    @Transactional
    @Query("delete from PushHistory p where p.createdAt < :cutoff")
    int deleteByCreatedAtBefore(@Param("cutoff") LocalDateTime cutoff);
}
