package com.qmdm.repository;

import com.qmdm.model.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long>,
        JpaSpecificationExecutor<AuditLog> {

    /**
     * Ретеншен журнала аудита: удаление записей, созданных раньше {@code cutoff}.
     *
     * <p>Колонка {@code created_at} — {@code TIMESTAMPTZ} ({@link OffsetDateTime}), поэтому
     * и cutoff того же типа: сравнение идёт по абсолютному моменту, независимо от TZ контура.
     * {@code @Transactional} на методе — джоб вызывает удаление вне HTTP-запроса.
     */
    @Modifying
    @Transactional
    @Query("delete from AuditLog a where a.createdAt < :cutoff")
    int deleteByCreatedAtBefore(@Param("cutoff") OffsetDateTime cutoff);
}
