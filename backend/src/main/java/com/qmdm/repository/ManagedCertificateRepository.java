package com.qmdm.repository;

import com.qmdm.model.ManagedCertificate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Репозиторий публичных CA-сертификатов (G9).
 */
@Repository
public interface ManagedCertificateRepository extends JpaRepository<ManagedCertificate, Long> {

    /** Поиск по хешу содержимого — дедупликация при загрузке. */
    Optional<ManagedCertificate> findBySha256(String sha256);

    boolean existsBySha256(String sha256);

    /**
     * Сертификаты, привязанные к конфигурации (для раздачи устройству).
     *
     * <p>Нативный запрос по таблице связи {@code configuration_certificates}: она не смоделирована
     * сущностью (нужна только для чтения привязок, как и {@code configuration_applications}
     * в HMDM-схеме), поэтому JPQL-джойн по ней невозможен.
     */
    @Query(value = "SELECT c.* FROM managed_certificates c "
                 + "JOIN configuration_certificates cc ON cc.certificate_id = c.id "
                 + "WHERE cc.configuration_id = :configurationId ORDER BY c.name",
           nativeQuery = true)
    List<ManagedCertificate> findByConfigurationId(@Param("configurationId") String configurationId);
}

