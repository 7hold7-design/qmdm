package com.qmdm.repository;

import com.qmdm.model.AppSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Доступ к несекретным настройкам панели ({@code app_settings}). */
@Repository
public interface AppSettingRepository extends JpaRepository<AppSetting, String> {
}
