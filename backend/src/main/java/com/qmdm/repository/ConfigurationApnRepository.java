package com.qmdm.repository;

import com.qmdm.model.ConfigurationApn;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ConfigurationApnRepository extends JpaRepository<ConfigurationApn, Long> {
    List<ConfigurationApn> findByConfigurationId(String configurationId);
    void deleteByConfigurationId(String configurationId);
}
