package com.qmdm.repository;

import com.qmdm.model.DeviceProfileCollection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * Элементы коллекций профилей (Phase 3): приложения, файлы, APN, действия, настройки приложений.
 */
public interface DeviceProfileCollectionRepository extends JpaRepository<DeviceProfileCollection, Long> {

    /** Элементы одного профиля в порядке отображения. */
    List<DeviceProfileCollection> findByProfileIdOrderByPositionAscIdAsc(String profileId);

    /** Элементы нескольких профилей — одним запросом (сборка конфигурации, джобы). */
    List<DeviceProfileCollection> findByProfileIdIn(Collection<String> profileIds);

    /**
     * Массовое удаление коллекций профиля: сохранение коллекций — это «удалить и записать заново»,
     * а производный delete у Hibernate ставит DELETE после INSERT и нарушает уникальность
     * {@code (profile_id, kind, item_key)} (как у {@code DeviceProfileSettingRepository}).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from DeviceProfileCollection c where c.profileId = :profileId")
    int deleteAllByProfileId(@Param("profileId") String profileId);

    long countByProfileId(String profileId);
}
