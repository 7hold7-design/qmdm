package com.qmdm.repository;

import com.qmdm.model.GeofenceDeviceState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface GeofenceDeviceStateRepository extends JpaRepository<GeofenceDeviceState, Long> {

    Optional<GeofenceDeviceState> findByGeofenceIdAndDeviceId(String geofenceId, String deviceId);

    List<GeofenceDeviceState> findByDeviceId(String deviceId);

    /** Каскад при удалении зоны: состояние «внутри/снаружи» без зоны смысла не имеет. */
    @Modifying
    @Transactional
    @Query("DELETE FROM GeofenceDeviceState s WHERE s.geofenceId = :geofenceId")
    int deleteByGeofenceId(@Param("geofenceId") String geofenceId);

    /** Каскад при удалении устройства (вызывается из DeviceService). */
    @Modifying
    @Transactional
    @Query("DELETE FROM GeofenceDeviceState s WHERE s.deviceId = :deviceId")
    int deleteByDeviceId(@Param("deviceId") String deviceId);
}
