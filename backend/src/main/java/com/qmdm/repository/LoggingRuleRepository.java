package com.qmdm.repository;

import com.qmdm.model.LoggingRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LoggingRuleRepository extends JpaRepository<LoggingRule, Long> {

    List<LoggingRule> findByConfigurationId(String configurationId);

    List<LoggingRule> findByConfigurationIdAndActiveTrue(String configurationId);

    @Modifying
    @Query("delete from LoggingRule r where r.configuration.id = :id")
    int deleteByConfigurationId(@Param("id") String configurationId);
}
