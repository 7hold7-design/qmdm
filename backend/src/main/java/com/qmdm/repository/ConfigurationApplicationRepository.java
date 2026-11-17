package com.qmdm.repository;

import com.qmdm.model.ConfigurationApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ConfigurationApplicationRepository extends JpaRepository<ConfigurationApplication, Long> {
    List<ConfigurationApplication> findByConfigurationId(String configurationId);

//поиск по configurationId и applicationId
List<ConfigurationApplication> findByConfigurationIdAndApplicationId(String configurationId, String applicationId);

void deleteByConfigurationId(String configurationId);
boolean existsByConfigurationIdAndApplicationId(String configurationId, String applicationId);
//
void deleteByConfigurationIdAndApplicationId(String configurationId, String applicationId);
//ConfigurationApplication findByConfigurationIdAndApplicationId(String configurationId, String applicationId);
List<ConfigurationApplication> findByApplicationId(String applicationId);
}
