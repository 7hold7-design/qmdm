package com.qmdm.repository;

import com.qmdm.model.Alert;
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
public interface AlertRepository extends JpaRepository<Alert, Long>,
        JpaSpecificationExecutor<Alert> {

    /** Число неподтверждённых оповещений — для бейджа в UI. */
    long countByAcknowledgedFalse();

    long countByDeviceId(String deviceId);

    /** Каскад при удалении устройства: оповещения без устройства не имеют смысла. */
    @Modifying
    @Transactional
    @Query("DELETE FROM Alert a WHERE a.deviceId = :deviceId")
    int deleteByDeviceId(@Param("deviceId") String deviceId);

    /** Каскад при удалении зоны. */
    @Modifying
    @Transactional
    @Query("DELETE FROM Alert a WHERE a.geofenceId = :geofenceId")
    int deleteByGeofenceId(@Param("geofenceId") String geofenceId);

    /** Ретеншен: удаление оповещений старше границы. */
    @Modifying
    @Transactional
    @Query("DELETE FROM Alert a WHERE a.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);

    List<Alert> findTop50ByOrderByCreatedAtDesc();
}
