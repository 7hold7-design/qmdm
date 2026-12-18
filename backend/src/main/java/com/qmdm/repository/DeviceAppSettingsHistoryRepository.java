package com.qmdm.repository;

import com.qmdm.model.DeviceAppSettingsHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/** Журнал изменений «Настроек приложений» (техдолг №45.3). */
@Repository
public interface DeviceAppSettingsHistoryRepository extends JpaRepository<DeviceAppSettingsHistory, Long> {

    /** Все изменения устройства (новейшие первыми) — таймлайн в панели. */
    Page<DeviceAppSettingsHistory> findByDeviceNumberOrderByDetectedAtDesc(String deviceNumber, Pageable pageable);

    /** Изменения конкретной настройки устройства (новейшие первыми). */
    Page<DeviceAppSettingsHistory> findByDeviceNumberAndPackageIdAndNameOrderByDetectedAtDesc(
            String deviceNumber, String packageId, String name, Pageable pageable);

    /** Ретеншен: удаление записей старше срока. */
    int deleteByDetectedAtBefore(LocalDateTime cutoff);
}
