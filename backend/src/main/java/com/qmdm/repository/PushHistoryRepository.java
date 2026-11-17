package com.qmdm.repository;

import com.qmdm.model.PushHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PushHistoryRepository
        extends JpaRepository<PushHistory, Long>,
                JpaSpecificationExecutor<PushHistory> {
}
