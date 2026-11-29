package com.qmdm.repository;

import com.qmdm.model.ConfigurationCertificate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Репозиторий привязок CA-сертификатов к конфигурациям (G9).
 *
 * <p><b>Почему удаления — bulk-запросы, а не derived-методы.</b> У таблицы есть уникальный
 * ключ {@code ux_configuration_certificates (configuration_id, certificate_id)}. Derived-метод
 * {@code deleteBy...} в Spring Data сначала <i>загружает</i> сущности, а SQL-DELETE выполняется
 * лишь при flush — и Hibernate ставит INSERT раньше DELETE. При сохранении конфигурации, где
 * остаются те же сертификаты, это давало
 * {@code duplicate key … constraint [ux_configuration_certificates]} (дефект найден на проде
 * 2026-11-29). Bulk-запрос выполняется <b>немедленно</b> — то есть до вставки новых привязок.
 */
@Repository
public interface ConfigurationCertificateRepository extends JpaRepository<ConfigurationCertificate, Long> {

    List<ConfigurationCertificate> findByConfigurationId(String configurationId);

    /** Полная замена привязок: удаляем НЕМЕДЛЕННО, потом вставляем (см. javadoc класса). */
    @Modifying(flushAutomatically = true)
    @Query("delete from ConfigurationCertificate c where c.configurationId = :configurationId")
    void deleteByConfigurationId(@Param("configurationId") String configurationId);

    /** Отвязка сертификата от всех конфигураций (при удалении сертификата). */
    @Modifying(flushAutomatically = true)
    @Query("delete from ConfigurationCertificate c where c.certificateId = :certificateId")
    void deleteByCertificateId(@Param("certificateId") Long certificateId);

    /** Сколько конфигураций используют сертификат (для предупреждения при удалении). */
    long countByCertificateId(Long certificateId);

    /** Сколько CA-сертификатов привязано к конфигурации (для compliance). */
    long countByConfigurationId(String configurationId);
}
