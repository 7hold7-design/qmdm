package com.qmdm.repository;

import com.qmdm.model.Configuration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface ConfigurationRepository extends JpaRepository<Configuration, String> {
/** Для резолва configurationName при импорте. */
Optional<Configuration> findFirstByName(String name);
}
