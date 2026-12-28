package com.qmdm.repository;

import com.qmdm.model.AppBundleItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AppBundleItemRepository extends JpaRepository<AppBundleItem, Long> {

    List<AppBundleItem> findByBundleIdOrderBySortOrderAsc(String bundleId);

    void deleteByBundleId(String bundleId);

    long countByApplicationId(String applicationId);
}
