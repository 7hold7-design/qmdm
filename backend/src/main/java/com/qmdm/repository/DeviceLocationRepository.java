package com.qmdm.repository;

import com.qmdm.model.DeviceLocation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface DeviceLocationRepository extends JpaRepository<DeviceLocation, Long> {

    /** История точек устройства, новейшие первыми. */
    Page<DeviceLocation> findByDeviceIdOrderByTsDesc(String deviceId, Pageable pageable);

    /** Последняя известная точка устройства. */
    Optional<DeviceLocation> findFirstByDeviceIdOrderByTsDesc(String deviceId);

    /** Ретеншен: удаление точек, принятых раньше cutoff. */
    @Modifying
    @Transactional
    @Query("DELETE FROM DeviceLocation l WHERE l.deviceId IN :deviceIds AND l.receivedAt < :cutoff")
    int deleteByDeviceIdInAndReceivedAtBefore(@Param("deviceIds") List<String> deviceIds,
                                              @Param("cutoff") OffsetDateTime cutoff);

    /**
     * Ретеншен по глобальному сроку ({@code retention.location.days}): удаление точек,
     * принятых раньше {@code cutoff}, <b>по всему парку</b>.
     *
     * <p>Раньше чистка шла по конфигурациям устройств, поэтому устройства без конфигурации
     * не чистились вовсе. Глобальная политика делает поведение предсказуемым.
     * Покрывается индексом {@code (received_at)}.
     */
    @Modifying
    @Transactional
    @Query("DELETE FROM DeviceLocation l WHERE l.receivedAt < :cutoff")
    int deleteByReceivedAtBefore(@Param("cutoff") OffsetDateTime cutoff);

    /** Для отчётов: точки устройства в границах периода (по времени приёма). */
    List<DeviceLocation> findByDeviceIdAndReceivedAtBetweenOrderByTsDesc(String deviceId,
                                                                        OffsetDateTime from,
                                                                        OffsetDateTime to);

    /**
     * Трек устройства за период (по времени точки на устройстве, {@code ts}).
     * Порядок — возрастание: линия трека рисуется от старой точки к новой.
     * Покрывается индексом {@code (device_id, ts DESC)} — обратное чтение допустимо.
     */
    List<DeviceLocation> findByDeviceIdAndTsBetweenOrderByTsAsc(String deviceId,
                                                               long from,
                                                               long to,
                                                               Pageable pageable);

    /** Число точек устройства в периоде {@code ts} — для оценки необходимости прореживания. */
    long countByDeviceIdAndTsBetween(String deviceId, long from, long to);
}
