package com.qmdm.mapper;

import com.qmdm.dto.hmdm.CommandRequest;
import com.qmdm.dto.hmdm.ServerConfig;
import com.qmdm.model.Command;
import com.qmdm.model.Configuration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты мапперов контура устройства ({@code dto/hmdm/}).
 *
 * <p>{@code ServerConfigMapper} — плоские поля конфигурации; критично, что {@code Boolean}
 * нормализуются в примитивы ({@code null → false}), а дефолты {@code iconSize="140"} и
 * {@code systemUpdateType=0} сохранены. {@code lock}/{@code lockMessage} и коллекции
 * заполняет сервис — здесь они должны остаться нетронутыми (не {@code true}).
 *
 * <p>{@code CommandRequestMapper} — {@code type → String} (null-safe) и
 * {@code expiresAt → epoch seconds}.
 */
class DeviceMappersTest {

    // ==================== ServerConfigMapper ====================

    @Test
    @DisplayName("ServerConfigMapper: null-Boolean -> false (флаги конфигурации)")
    void booleanFlagsDefaultToFalse() {
        Configuration config = new Configuration();
        config.setId("cfg-1");

        ServerConfig sc = ServerConfigMapper.INSTANCE.toServerConfig(config);

        assertFalse(sc.getKioskMode());
        assertFalse(sc.getDisplayStatus());
        assertFalse(sc.getFactoryReset());
        assertFalse(sc.getReboot());
        assertFalse(sc.getDisableLocation());
        assertFalse(sc.getUsbStorage());
        assertFalse(sc.getKioskHome());
        assertFalse(sc.getKioskScreenOn());
        assertFalse(sc.getShowWifi());
        assertFalse(sc.getPermissive());
    }

    @Test
    @DisplayName("ServerConfigMapper: true-флаги и переименование blockstatusbar -> lockStatusBar")
    void flagsAndRenamesPreserved() {
        Configuration config = new Configuration();
        config.setId("cfg-2");
        config.setKioskMode(true);
        config.setDisableScreenshots(true);
        config.setBlockstatusbar(true);
        config.setMainApp("kz.qurity.mdm.launcher");

        ServerConfig sc = ServerConfigMapper.INSTANCE.toServerConfig(config);

        assertTrue(sc.getKioskMode());
        assertTrue(sc.getDisableScreenshots());
        assertTrue(sc.getLockStatusBar());
        assertEquals("kz.qurity.mdm.launcher", sc.getMainApp());
    }

    @Test
    @DisplayName("ServerConfigMapper: дефолты iconSize='140', systemUpdateType=0 и трансляция scheduleAppUpdate")
    void defaultsForIconSizeAndUpdateType() {
        Configuration config = new Configuration();
        config.setId("cfg-3");

        ServerConfig sc = ServerConfigMapper.INSTANCE.toServerConfig(config);

        assertEquals("140", sc.getIconSize());
        assertEquals(0, sc.getSystemUpdateType());
        // Расписание обновлений приложений ТРАНСЛИРУЕТСЯ из конфигурации: раньше mapper жёстко
        // ставил false, и тумблер «Обновлять приложения по расписанию» не влиял на устройство
        // (клиент включал расписание по одному лишь наличию окна).
        assertNull(sc.getScheduleAppUpdate());
        assertNull(sc.getNewNumber());

        config.setIconSize("200");
        config.setSystemUpdateType(2);
        config.setScheduleAppUpdate(true);
        ServerConfig sc2 = ServerConfigMapper.INSTANCE.toServerConfig(config);
        assertEquals("200", sc2.getIconSize());
        assertEquals(2, sc2.getSystemUpdateType());
        assertTrue(sc2.getScheduleAppUpdate());
    }

    @Test
    @DisplayName("ServerConfigMapper: lock/lockMessage/коллекции НЕ заполняются (их ставит сервис)")
    void serviceOwnedFieldsLeftUntouched() {
        Configuration config = new Configuration();
        config.setId("cfg-4");
        config.setLock(true);
        config.setLockMessage("from config");

        ServerConfig sc = ServerConfigMapper.INSTANCE.toServerConfig(config);

        assertNull(sc.getLock(), "lock вычисляется сервисом как config.lock || device.locked");
        assertNull(sc.getLockMessage(), "приоритет у текста устройства — решает сервис");
        // В ServerConfig коллекции инициализированы пустыми LinkedList; маппер их не трогает (ignore).
        assertTrue(sc.getApplications().isEmpty());
        assertTrue(sc.getApplicationSettings().isEmpty());
        assertTrue(sc.getFiles().isEmpty());
        assertTrue(sc.getActions().isEmpty());
    }

    // ==================== CommandRequestMapper ====================

    @Test
    @DisplayName("CommandRequestMapper: type -> String, expiresAt -> epoch seconds")
    void commandRequestMapsTypeAndExpiry() {
        Command command = new Command();
        command.setId("cmd-1");
        command.setDeviceId("dev-1");
        command.setType(Command.CommandType.REBOOT);
        command.setParameters(Map.of("k", "v"));
        LocalDateTime expiry = LocalDateTime.of(2030, 1, 1, 0, 0, 0);
        command.setExpiresAt(expiry);

        CommandRequest request = CommandRequestMapper.INSTANCE.toRequest(command);

        assertEquals("cmd-1", request.getId());
        assertEquals("REBOOT", request.getType());
        assertEquals(Map.of("k", "v"), request.getParameters());
        assertEquals(expiry.toEpochSecond(java.time.ZoneOffset.UTC), request.getExpiresAt());
    }

    @Test
    @DisplayName("CommandRequestMapper: null-тип и null-expiresAt не роняют маппер")
    void commandRequestNullSafe() {
        Command command = new Command();
        command.setId("cmd-2");
        command.setType(null);
        command.setExpiresAt(null);

        CommandRequest request = CommandRequestMapper.INSTANCE.toRequest(command);

        assertEquals("cmd-2", request.getId());
        assertNull(request.getType());
        assertNull(request.getExpiresAt());
    }

    // ============ Дочерние мапперы контура устройства ============

    @Test
    @DisplayName("ApplicationSettingMapper: type/readOnly -> примитивы, lastUpdate-дефолт")
    void applicationSettingPrimitives() {
        com.qmdm.model.ConfigurationApplicationSetting setting =
                new com.qmdm.model.ConfigurationApplicationSetting();
        setting.setPackageId("com.example.app");
        setting.setName("timeout");
        setting.setValue("30");
        setting.setReadonly(true);
        setting.setType(null);
        setting.setLastUpdate(null);

        long before = System.currentTimeMillis();
        com.qmdm.dto.hmdm.ApplicationSetting dto = ApplicationSettingMapper.INSTANCE.toDto(setting);

        assertEquals("com.example.app", dto.getPackageId());
        assertEquals(0, dto.getType(), "null type -> 0");
        assertTrue(dto.isReadOnly());
        assertTrue(dto.getLastUpdate() >= before, "null lastUpdate -> текущее время");
    }

    @Test
    @DisplayName("RemoteFileMapper: path<-devicePath, url<-externalUrl (fallback filePath)")
    void remoteFileUrlFallback() {
        com.qmdm.model.ConfigurationFile withExternal = new com.qmdm.model.ConfigurationFile();
        withExternal.setDevicePath("/sdcard/a.txt");
        withExternal.setFilePath("/local/a.txt");
        withExternal.setExternalUrl("https://cdn/a.txt");
        withExternal.setChecksum("abc");
        withExternal.setLastUpdate(123L);

        com.qmdm.dto.hmdm.RemoteFile r1 = RemoteFileMapper.INSTANCE.toDto(withExternal);
        assertEquals("/sdcard/a.txt", r1.getPath());
        assertEquals("https://cdn/a.txt", r1.getUrl());
        assertEquals("abc", r1.getChecksum());
        assertEquals(123L, r1.getLastUpdate());

        // Без externalUrl берётся filePath
        withExternal.setExternalUrl(null);
        assertEquals("/local/a.txt", RemoteFileMapper.INSTANCE.toDto(withExternal).getUrl());
    }

    @Test
    @DisplayName("ActionMapper: поля копируются по имени")
    void actionMapsByName() {
        com.qmdm.model.ConfigurationAction action = new com.qmdm.model.ConfigurationAction();
        action.setAction("android.intent.action.VIEW");
        action.setCategories("android.intent.category.DEFAULT");
        action.setPackageId("com.example.app");
        action.setActivity(".MainActivity");
        action.setSchemes("https");
        action.setHosts("example.com");
        action.setMimeTypes("text/plain");

        com.qmdm.dto.hmdm.Action dto = ActionMapper.INSTANCE.toDto(action);

        assertEquals("android.intent.action.VIEW", dto.getAction());
        assertEquals("android.intent.category.DEFAULT", dto.getCategories());
        assertEquals("com.example.app", dto.getPackageId());
        assertEquals(".MainActivity", dto.getActivity());
        assertEquals("https", dto.getSchemes());
        assertEquals("example.com", dto.getHosts());
        assertEquals("text/plain", dto.getMimeTypes());
    }
}
