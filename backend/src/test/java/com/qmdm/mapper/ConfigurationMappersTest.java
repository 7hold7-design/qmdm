package com.qmdm.mapper;

import com.qmdm.dto.ApplicationInfo;
import com.qmdm.dto.ConfigurationResponse;
import com.qmdm.model.Application;
import com.qmdm.model.ApplicationVersion;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApplication;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
/**
 * Тесты мапперов контура панели ({@code dto/}).
 *
 * <p>Закрепляют контракт, унаследованный от прежнего ручного кода: переименования полей,
 * нормализацию {@code null}-обёрток в дефолты и вычисляемые поля. Плюс проверяют, что
 * {@code unmappedTargetPolicy = ERROR} не «подменил» правило неявным маппингом.
 */
class ConfigurationMappersTest {

    // ==================== ConfigurationMapper ====================

    @Test
    @DisplayName("ConfigurationMapper: переименования usedefaultdesign/blockstatusbar")
    void configurationRenamesFields() {
        Configuration config = new Configuration();
        config.setId("cfg-1");
        config.setName("Kiosk");
        config.setUsedefaultdesign(true);
        config.setBlockstatusbar(true);
        config.setShowWifi(false);

        ConfigurationResponse response = ConfigurationMapper.INSTANCE.toResponse(config);

        assertEquals("cfg-1", response.getId());
        assertEquals("Kiosk", response.getName());
        assertEquals(Boolean.TRUE, response.getUseDefaultDesign());
        assertEquals(Boolean.TRUE, response.getLockStatusBar());
        assertEquals(Boolean.FALSE, response.getShowWifi());
    }

    @Test
    @DisplayName("ConfigurationMapper: коллекции остаются пустыми (их ставит сервис)")
    void configurationIgnoresCollections() {
        Configuration config = new Configuration();
        config.setId("cfg-2");

        ConfigurationResponse response = ConfigurationMapper.INSTANCE.toResponse(config);

        // В ConfigurationResponse коллекции инициализированы пустыми списками;
        // маппер их не трогает (ignore) — сервис подменяет значениями из репозиториев.
        assertTrue(response.getApplications().isEmpty());
        assertTrue(response.getApplicationSettings().isEmpty());
        assertTrue(response.getFiles().isEmpty());
        assertTrue(response.getActions().isEmpty());
        assertTrue(response.getLoggingRules().isEmpty());
    }

    // ============ ConfigurationApplicationMapper ============

    private ConfigurationApplication link(String appId, String pkg, String appName) {
        Application app = new Application();
        app.setId(appId);
        app.setPkg(pkg);
        app.setName(appName);

        ConfigurationApplication ca = new ConfigurationApplication();
        ca.setApplication(app);
        return ca;
    }

    @Test
    @DisplayName("ConfigurationApplicationMapper: null-поля -> дефолты, action=install")
    void applicationDefaultsOnNulls() {
        ApplicationInfo info = ConfigurationApplicationMapper.INSTANCE
                .toResponse(link("a1", "com.example.app", "Example"));

        assertEquals("a1", info.getId());
        assertEquals("com.example.app", info.getPkg());
        assertEquals("Example", info.getName());
        assertEquals(Boolean.FALSE, info.getRemove());
        assertEquals(Boolean.TRUE, info.getShowIcon());
        assertEquals(0, info.getSortOrder());
        assertEquals(0, info.getKeycode());
        assertEquals(Boolean.FALSE, info.getBottom());
        assertEquals(Boolean.FALSE, info.getLongtap());
        assertEquals("install", info.getAction());
        assertNull(info.getApplicationVersionId());
    }

    @Test
    @DisplayName("ConfigurationApplicationMapper: remove=true -> action=remove, флаги сохраняются")
    void applicationRemoveFlagDrivesAction() {
        ConfigurationApplication ca = link("a1", "com.example.app", "Example");
        ca.setRemove(true);
        ca.setShowIcon(false);
        ca.setSortOrder(7);
        ca.setKeycode(42);
        ca.setBottom(true);
        ca.setLongtap(true);

        ApplicationInfo info = ConfigurationApplicationMapper.INSTANCE.toResponse(ca);

        assertEquals(Boolean.TRUE, info.getRemove());
        assertEquals(Boolean.FALSE, info.getShowIcon());
        assertEquals(7, info.getSortOrder());
        assertEquals(42, info.getKeycode());
        assertEquals(Boolean.TRUE, info.getBottom());
        assertEquals(Boolean.TRUE, info.getLongtap());
        assertEquals("remove", info.getAction());
    }

    @Test
    @DisplayName("ConfigurationApplicationMapper: applicationVersionId из вложенной версии")
    void applicationPinnedVersionId() {
        ConfigurationApplication ca = link("a1", "com.example.app", "Example");
        ApplicationVersion version = new ApplicationVersion();
        version.setId(99L);
        ca.setApplicationVersion(version);

        assertEquals(99L, ConfigurationApplicationMapper.INSTANCE.toResponse(ca).getApplicationVersionId());
    }

    // ============ ConfigurationApplicationSettingMapper ============

    @Test
    @DisplayName("ConfigurationApplicationSettingMapper: переименования name/type/value/readonly")
    void applicationSettingRenames() {
        com.qmdm.model.ConfigurationApplicationSetting setting =
                new com.qmdm.model.ConfigurationApplicationSetting();
        setting.setId(5L);
        setting.setPackageId("com.example.app");
        setting.setName("screenOffTimeout");
        setting.setType(1);
        setting.setValue("30000");
        setting.setReadonly(true);
        setting.setLastUpdate(1700000000000L);

        com.qmdm.dto.ConfigurationApplicationSettingResponse dto =
                com.qmdm.mapper.ConfigurationApplicationSettingMapper.INSTANCE.toResponse(setting);

        assertEquals(5L, dto.getId());
        assertEquals("com.example.app", dto.getPackageId());
        assertEquals("screenOffTimeout", dto.getSettingName());
        assertEquals(1, dto.getSettingType());
        assertEquals("30000", dto.getSettingValue());
        assertTrue(dto.getReadOnly());
        assertEquals(1700000000000L, dto.getLastUpdate());
    }
}
