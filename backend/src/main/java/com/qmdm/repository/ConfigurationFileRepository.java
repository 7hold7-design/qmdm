package com.qmdm.repository;

import com.qmdm.model.ConfigurationFile;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ConfigurationFileRepository extends JpaRepository<ConfigurationFile, Long> {
    List<ConfigurationFile> findByConfigurationId(String configurationId);
    void deleteByConfigurationId(String configurationId);
}
