package com.qmdm.repository;

import com.qmdm.model.DeviceProfileSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * Значения настроек профилей (key/value; ключ — из белого списка {@code ProfileFieldRegistry}).
 */
public interface DeviceProfileSettingRepository extends JpaRepository<DeviceProfileSetting, Long> {

    List<DeviceProfileSetting> findByProfileId(String profileId);

    List<DeviceProfileSetting> findByProfileIdIn(Collection<String> profileIds);

    /**
     * Массовое удаление значений профиля.
     *
     * <p><b>Почему bulk-запрос, а не производный {@code deleteByProfileId}.</b> Изменение профиля —
     * это «удалить все значения и записать новые». Производный delete у Hibernate ставит DELETE
     * после INSERT, и уникальность {@code (profile_id, field_key)} нарушается. {@code clearAutomatically}
     * сбрасывает контекст, чтобы последующее чтение не вернуло удалённые строки из кеша.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from DeviceProfileSetting s where s.profileId = :profileId")
    int deleteAllByProfileId(@Param("profileId") String profileId);

    long countByProfileId(String profileId);
}

