package com.qmdm.repository;

import com.qmdm.model.Geofence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GeofenceRepository extends JpaRepository<Geofence, String> {

    /** Все включённые зоны — для оценочного джоба и проверки при поступлении координат. */
    List<Geofence> findByEnabledTrue();

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, String id);

    Optional<Geofence> findByName(String name);

    /** Зоны, применимые к устройству: без привязки либо с указанной группой/конфигурацией. */
    List<Geofence> findByEnabledTrueAndGroupIdIsNullAndConfigurationIdIsNull();
}
