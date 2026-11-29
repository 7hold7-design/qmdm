package com.qmdm.repository;

import com.qmdm.model.ApplicationVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ApplicationVersionRepository extends JpaRepository<ApplicationVersion, Long> {

    List<ApplicationVersion> findByApplicationIdOrderByCreatedAtDesc(String applicationId);

    Optional<ApplicationVersion> findByIdAndApplicationId(Long id, String applicationId);

    Optional<ApplicationVersion>
        findFirstByApplicationIdAndArchTypeAndDeprecatedFalseOrderByCreatedAtDesc(
                String applicationId, String archType);

    @Query("""
        SELECT v FROM ApplicationVersion v
        WHERE v.application.id = :appId
          AND v.deprecated = false
        ORDER BY v.createdAt DESC
        """)
    List<ApplicationVersion> findActiveByApplicationId(@Param("appId") String appId);

    long countByApplicationId(String applicationId);

    /** Есть ли хоть одна версия с таким URL (кроме указанной) — файл нельзя удалять. */
    boolean existsByUrlAndIdNot(String url, Long id);

    /** Есть ли хоть одна версия с таким URL (в любой конфигурации/приложении). */
    boolean existsByUrl(String url);
}
