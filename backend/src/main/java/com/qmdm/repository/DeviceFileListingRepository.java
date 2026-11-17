package com.qmdm.repository;

import com.qmdm.model.DeviceFileListing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface DeviceFileListingRepository extends JpaRepository<DeviceFileListing, Long> {

    /** Снимки каталогов устройства (новейшие первыми). */
    List<DeviceFileListing> findByDeviceIdOrderByCreatedAtDesc(String deviceId);

    /** Каскад при удалении устройства. */
    @Modifying
    @Transactional
    @Query("DELETE FROM DeviceFileListing l WHERE l.deviceId = :deviceId")
    int deleteByDeviceId(@Param("deviceId") String deviceId);

    /** Ретеншен: снимки каталогов «протухают» быстрее артефактов, срок — отдельный. */
    @Modifying
    @Transactional
    @Query("DELETE FROM DeviceFileListing l WHERE l.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
