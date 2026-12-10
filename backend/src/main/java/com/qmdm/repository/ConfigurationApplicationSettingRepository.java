package com.qmdm.repository;

import com.qmdm.model.ConfigurationApplicationSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ConfigurationApplicationSettingRepository extends JpaRepository<ConfigurationApplicationSetting, Long> {
    List<ConfigurationApplicationSetting> findByConfigurationId(String configurationId);

    /** Строка настройки конкретного приложения в конфигурации (применение значения устройства, №45.2). */
    java.util.Optional<ConfigurationApplicationSetting> findByConfigurationIdAndPackageIdAndName(
            String configurationId, String packageId, String name);

void deleteByConfigurationId(String configurationId);
}
