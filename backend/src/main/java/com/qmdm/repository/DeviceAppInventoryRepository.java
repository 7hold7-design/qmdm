package com.qmdm.repository;

import com.qmdm.model.DeviceAppInventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface DeviceAppInventoryRepository extends JpaRepository<DeviceAppInventory, Long> {

    /** Снимки инвентаря приложений устройства (новейшие первыми). */
    List<DeviceAppInventory> findByDeviceIdOrderByCreatedAtDesc(String deviceId);

    /** Каскад при удалении устройства. */
    @Modifying
    @Transactional
    @Query("DELETE FROM DeviceAppInventory a WHERE a.deviceId = :deviceId")
    int deleteByDeviceId(@Param("deviceId") String deviceId);

    /** Ретеншен: снимок нужен лишь для выбора приложений и быстро «протухает». */
    @Modifying
    @Transactional
    @Query("DELETE FROM DeviceAppInventory a WHERE a.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
