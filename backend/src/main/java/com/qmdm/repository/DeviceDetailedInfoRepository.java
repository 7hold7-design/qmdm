package com.qmdm.repository;

import com.qmdm.model.DeviceDetailedInfo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

public interface DeviceDetailedInfoRepository extends JpaRepository<DeviceDetailedInfo, Long> {

    @Modifying
    @Transactional
    @Query("DELETE FROM DeviceDetailedInfo d WHERE d.deviceId IN :deviceIds AND d.ts < :cutoff")
    int deleteByDeviceIdInAndTsBefore(@Param("deviceIds") List<String> deviceIds,
                                      @Param("cutoff") OffsetDateTime cutoff);

    /**
     * Последний снимок detailed info устройства — источник полей для оценки
     * соответствия (B1.1). Покрывается индексом {@code idx_ddi_device_ts (device_id, ts DESC)}.
     */
    java.util.Optional<DeviceDetailedInfo> findFirstByDeviceIdOrderByTsDesc(String deviceId);
}
