package com.qmdm.repository;

import com.qmdm.model.Device;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface DeviceRepository extends JpaRepository<Device, String>, JpaSpecificationExecutor<Device> {

    Optional<Device> findByDeviceId(String deviceId);

    /**
     * Отметка «устройство обратилось к серверу» — для <b>любого</b> запроса контура {@code /rest/**}
     * (см. {@code DeviceActivityInterceptor}). Массовый UPDATE: не поднимает сущность и не тянет её
     * события — активность нужно лишь зафиксировать.
     *
     * @return число изменённых строк (0 — устройства нет; это не ошибка)
     */
    @Modifying
    @Query("UPDATE Device d SET d.lastSeen = :ts WHERE d.deviceId = :deviceId")
    int touchLastSeen(@Param("deviceId") String deviceId, @Param("ts") LocalDateTime ts);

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

    /**
     * Устройства нескольких узлов — счётчик «в узле и подгруппах» и фильтр с
     * {@code includeDescendants=true} (список id поддерева считает {@code GroupTreePolicy}).
     */
    long countByGroupIdIn(Collection<String> groupIds);

    /** «Узел → число устройств» одним запросом: счётчики дерева групп (иначе N запросов на список). */
    @Query("select d.groupId, count(d) from Device d where d.groupId is not null group by d.groupId")
    List<Object[]> countDevicesByGroup();

    List<Device> findByGroupId(String groupId);

    /** Устройства нескольких узлов одним запросом (профили: всё поддерево группы). */
    List<Device> findByGroupIdIn(Collection<String> groupIds);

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

    /**
     * Аналитика (G13): устройства, поставленные на учёт по бакетам времени enrollment.
     *
     * <p>Native-запрос: {@code date_trunc}/{@code to_char} недоступны в JPQL.
     * {@code enrolled_at} — {@code TIMESTAMP WITHOUT TIME ZONE} (стенное время сервера),
     * поэтому бакет соответствует тому, что видел администратор.
     */
    @Query(value = """
            SELECT to_char(date_trunc(:unit, enrolled_at), :pattern) AS bucket, COUNT(*) AS cnt
            FROM devices
            WHERE enrolled_at >= :from AND enrolled_at < :to
            GROUP BY 1 ORDER BY 1
            """, nativeQuery = true)
    List<Object[]> countEnrollmentsByBucket(@Param("from") LocalDateTime from,
                                            @Param("to") LocalDateTime to,
                                            @Param("unit") String unit,
                                            @Param("pattern") String pattern);

}
