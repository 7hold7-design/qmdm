package com.qmdm.repository;

import com.qmdm.model.ConfigurationApplicationSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ConfigurationApplicationSettingRepository extends JpaRepository<ConfigurationApplicationSetting, Long> {
    List<ConfigurationApplicationSetting> findByConfigurationId(String configurationId);
void deleteByConfigurationId(String configurationId);
}
