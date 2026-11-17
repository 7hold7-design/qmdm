package com.qmdm.repository;

import com.qmdm.model.ConfigurationAction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ConfigurationActionRepository extends JpaRepository<ConfigurationAction, Long> {
    List<ConfigurationAction> findByConfigurationId(String configurationId);
    void deleteByConfigurationId(String configurationId);
}
