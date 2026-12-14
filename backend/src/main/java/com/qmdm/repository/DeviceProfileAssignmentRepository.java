package com.qmdm.repository;

import com.qmdm.model.DeviceProfileAssignment;
import com.qmdm.model.DeviceProfileAssignment.Scope;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/** Назначения профилей на узлы дерева групп и на устройства. */
public interface DeviceProfileAssignmentRepository extends JpaRepository<DeviceProfileAssignment, Long> {

    List<DeviceProfileAssignment> findByScopeAndTargetId(Scope scope, String targetId);

    /** Применимые профили для набора целей: узлы пути устройства + само устройство. */
    List<DeviceProfileAssignment> findByScopeAndTargetIdIn(Scope scope, Collection<String> targetIds);

    List<DeviceProfileAssignment> findByProfileId(String profileId);

    long countByProfileIdAndScope(String profileId, Scope scope);

    /** Аналог {@code deleteAllByProfileId} в setting-репозитории: bulk-delete + сброс контекста. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from DeviceProfileAssignment a where a.profileId = :profileId")
    int deleteAllByProfileId(@Param("profileId") String profileId);

    /** Полная замена набора профилей на цели (порядок приходит из панели). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from DeviceProfileAssignment a where a.scope = :scope and a.targetId = :targetId")
    int deleteAllByTarget(@Param("scope") Scope scope, @Param("targetId") String targetId);

    boolean existsByProfileIdAndScopeAndTargetId(String profileId, Scope scope, String targetId);
}

