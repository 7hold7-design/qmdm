package com.qmdm.repository;

import com.qmdm.model.DeviceLogEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface DeviceLogRepository
        extends JpaRepository<DeviceLogEntry, Long>,
                JpaSpecificationExecutor<DeviceLogEntry> {

    @Modifying
    @Query("delete from DeviceLogEntry l where l.receivedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);

    @Modifying
    @Query("delete from DeviceLogEntry l where l.deviceNumber = :number")
    int deleteByDeviceNumber(@Param("number") String number);

    /**
     * Ретеншен по устройствам конфигурации: удаление логов, ПРИНЯТЫХ сервером раньше
     * {@code cutoff}.
     *
     * <p>Фильтр по {@code received_at} (время приёма сервером), а не по {@code timestamp}
     * (часы устройства): врут часы на устройстве или нет — политика хранения соблюдается.
     * Покрывается индексом {@code idx_dlog_received_at} (миграция V25).
     *
     * <p>{@code @Transactional} на методе — как в {@code DeviceDetailedInfoRepository}:
     * джоб вызывает удаление вне HTTP-запроса, транзакцию задаём явно.
     */
    @Modifying
    @Transactional
    @Query("delete from DeviceLogEntry l where l.deviceNumber in :numbers and l.receivedAt < :cutoff")
    int deleteByDeviceNumberInAndReceivedAtBefore(@Param("numbers") List<String> numbers,
                                                 @Param("cutoff") LocalDateTime cutoff);
}
