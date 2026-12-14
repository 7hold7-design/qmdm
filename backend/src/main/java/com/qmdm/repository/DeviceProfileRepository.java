package com.qmdm.repository;

import com.qmdm.model.DeviceProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Профили устройств (SOTI-подобная модель): CRUD + поиск по имени. */
public interface DeviceProfileRepository extends JpaRepository<DeviceProfile, String> {

    List<DeviceProfile> findAllByOrderByNameAsc();

    List<DeviceProfile> findByNameContainingIgnoreCaseOrderByNameAsc(String search);

    Optional<DeviceProfile> findByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCase(String name);

    List<DeviceProfile> findByIdIn(List<String> ids);
}
