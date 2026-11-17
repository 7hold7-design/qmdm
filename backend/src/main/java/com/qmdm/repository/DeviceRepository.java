package com.qmdm.repository;

import com.qmdm.model.Device;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface DeviceRepository extends JpaRepository<Device, String>, JpaSpecificationExecutor<Device> {

    Optional<Device> findByDeviceId(String deviceId);

    List<Device> findByStatus(Device.DeviceStatus status);

    List<Device> findAllByConfigurationId(String configurationId);
    List<Device> findByConfigurationId(String configurationId);

    @Query("SELECT d FROM Device d WHERE d.lastSeen < :timeout")
    List<Device> findInactiveDevices(@Param("timeout") LocalDateTime timeout);

    @Query("SELECT COUNT(d) FROM Device d WHERE d.status = :status")
    long countByStatus(@Param("status") Device.DeviceStatus status);

    boolean existsByDeviceId(String deviceId);

    void deleteByDeviceId(String deviceId);

    // ============================================================
    // Группы
    // ============================================================
    long countByGroupId(String groupId);

    List<Device> findByGroupId(String groupId);

    /** Для фильтра «без группы» (URL: /api/devices?groupId=__none__) */
    List<Device> findByGroupIdIsNull();

    @Modifying
    @Query("UPDATE Device d SET d.groupId = null WHERE d.groupId = :groupId")
    void clearGroup(@Param("groupId") String groupId);

    @Modifying
    @Query("UPDATE Device d SET d.groupId = :groupId, d.updatedAt = CURRENT_TIMESTAMP WHERE d.id IN :ids")
    int bulkAssignGroup(@Param("groupId") String groupId, @Param("ids") List<String> ids);
    /**
     * Поиск устройства по IMEI в JSONB полях (properties, info) или по device_id.
     * Используется для строгой регистрации по QR-коду.
     */
    @Query(value = "SELECT * FROM devices WHERE device_id = :imei OR properties->>'imei' = :imei OR info->>'imei' = :imei LIMIT 1", nativeQuery = true)
    Optional<Device> findByImeiOrDeviceId(@Param("imei") String imei);

}
