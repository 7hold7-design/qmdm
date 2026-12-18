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

    /**
     * Массовое подтверждение ВСЕХ неподтверждённых оповещений («подтвердить все» в журнале).
     *
     * <p>Одним оператором {@code UPDATE}, а не загрузкой сущностей: журнал за срок хранения
     * (90 дней по умолчанию) может содержать десятки тысяч записей, и построчная выгрузка ради
     * трёх полей была бы лишней работой на транзакцию. Явных {@code null}-параметров нет —
     * только {@code ids}-независимое условие, поэтому переносимость запроса не зависит от
     * вывода типов СУБД ({@code 02-server-backend.md} §2.8 — значения не конкатенируются).
     *
     * <p>Подтверждённые записи не трогаются: повторный вызов не переписывает автора и время
     * первого разбора (идемпотентность, {@code 02-server-backend.md} §3.6). Колонка объявлена
     * {@code NOT NULL DEFAULT FALSE} (V27), поэтому {@code = false} покрывает все
     * неподтверждённые строки.
     *
     * @return сколько оповещений фактически подтверждено (0 — если неподтверждённых нет)
     */
    @Modifying
    @Transactional
    @Query("UPDATE Alert a SET a.acknowledged = true, a.acknowledgedAt = :now, a.acknowledgedBy = :username "
            + "WHERE a.acknowledged = false")
    int acknowledgeAllUnacknowledged(@Param("now") LocalDateTime now, @Param("username") String username);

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
