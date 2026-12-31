package com.qmdm.mapper;

import com.qmdm.dto.hmdm.ServerConfig;
import com.qmdm.model.Configuration;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link Configuration} → {@link ServerConfig} (конфигурация для устройства).
 *
 * <p>Покрывает <b>плоские</b> поля. {@code Boolean}-флаги нормализуются из {@code null}
 * в {@code false} ({@link MapperSupport#boolOrFalse}) — поведение прежнего ручного кода.
 * Исключения, требующие данных самого устройства либо внешних сервисов, остаются в
 * {@code DeviceService} и здесь <b>намеренно игнорируются</b>:
 * <ul>
 *   <li>{@code lock} — вычисляется как {@code config.lock || device.locked};</li>
 *   <li>{@code lockMessage} — приоритет у индивидуального текста устройства;</li>
 *   <li>{@code applications} — резолв версии по архитектуре CPU ({@code ApplicationVersionService});</li>
 *   <li>{@code applicationSettings}, {@code files}, {@code actions} — заполняются из репозиториев.</li>
 * </ul>
 *
 * <p>{@code unmappedTargetPolicy = ERROR}: новое поле в {@link ServerConfig} без пары
 * в сущности <b>сломает сборку</b> (защита от тихого выпадения настройки на устройстве).
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ServerConfigMapper {

    ServerConfigMapper INSTANCE = Mappers.getMapper(ServerConfigMapper.class);

    // --- имена не совпадают ---
    @Mapping(target = "lockStatusBar", source = "blockstatusbar")
    @Mapping(target = "iconSize",
            expression = "java(com.qmdm.mapper.MapperSupport.iconSizeOrDefault(config.getIconSize()))")
    @Mapping(target = "systemUpdateType",
            expression = "java(com.qmdm.mapper.MapperSupport.intOrZero(config.getSystemUpdateType()))")
    @Mapping(target = "newNumber", ignore = true)

    // --- нормализуемые Boolean (null -> false) ---
    @Mapping(target = "displayStatus",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getDisplayStatus()))")
    @Mapping(target = "kioskMode",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskMode()))")
    @Mapping(target = "factoryReset",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getFactoryReset()))")
    @Mapping(target = "reboot",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getReboot()))")
    @Mapping(target = "disableLocation",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getDisableLocation()))")
    @Mapping(target = "usbStorage",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getUsbStorage()))")
    @Mapping(target = "autoBrightness",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getAutoBrightness()))")
    @Mapping(target = "manageTimeout",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getManageTimeout()))")
    @Mapping(target = "lockVolume",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getLockVolume()))")
    @Mapping(target = "manageVolume",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getManageVolume()))")
    @Mapping(target = "kioskHome",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskHome()))")
    @Mapping(target = "kioskRecents",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskRecents()))")
    @Mapping(target = "kioskNotifications",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskNotifications()))")
    @Mapping(target = "kioskSystemInfo",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskSystemInfo()))")
    @Mapping(target = "kioskKeyguard",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskKeyguard()))")
    @Mapping(target = "kioskLockButtons",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskLockButtons()))")
    @Mapping(target = "kioskScreenOn",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskScreenOn()))")
    @Mapping(target = "runDefaultLauncher",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getRunDefaultLauncher()))")
    @Mapping(target = "lockSafeSettings",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getLockSafeSettings()))")
    @Mapping(target = "permissive",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getPermissive()))")
    @Mapping(target = "blockUnlistedApps",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getBlockUnlistedApps()))")
    @Mapping(target = "suspendHiddenApps",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getSuspendHiddenApps()))")
    @Mapping(target = "uninstallUnlistedApps",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getUninstallUnlistedApps()))")
    @Mapping(target = "adminTotpAllowed",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrTrue(config.getAdminTotpAllowed()))")
    @Mapping(target = "kioskExit",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getKioskExit()))")
    @Mapping(target = "disableScreenshots",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getDisableScreenshots()))")
    @Mapping(target = "autostartForeground",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getAutostartForeground()))")
    /**
     * Wi-Fi: учитывает правило «гасить Wi-Fi при активном APN и роуминге» (V61). Решение принимает
     * сервер (на устройство уходит готовое значение {@code wifi}), поэтому клиентский код переключения
     * Wi-Fi не меняется — см. {@link MapperSupport#effectiveWifi}.
     */
    @Mapping(target = "wifi",
            expression = "java(com.qmdm.mapper.MapperSupport.effectiveWifi(config.getWifi(),"
                    + " config.getApnOverrideEnabled(), config.getAllowDataRoaming(),"
                    + " config.getTurnOffWifiWithApn()))")
    @Mapping(target = "showWifi",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getShowWifi()))")

    // --- appPermissions: перевод словаря панели (/api/**) в словарь устройства (/rest/**) ---
    // Панель пишет auto_all / auto_ask_location / auto_deny_location / ask_user, клиент
    // понимает только asklocation / denylocation / askall (а «выдать всё» — как null).
    // Без перевода ни одна ветка клиента не совпадала, и стратегия всегда вырождалась
    // в «выдать всё». Перевод — на единственной точке сборки контура устройства.
    @Mapping(target = "appPermissions",
            expression = "java(com.qmdm.util.AppPermissionStrategy.toDeviceValue(config.getAppPermissions()))")

    // --- заполняется сервисом (нужны устройство / репозитории / резолв версий) ---
    @Mapping(target = "lock", ignore = true)
    @Mapping(target = "lockMessage", ignore = true)
    // Привязка к ICCID — per-device поле (devices.bound_iccid), ставится в DeviceService.
    @Mapping(target = "allowedIccid", ignore = true)
    // Режим «Потеряно» — per-device поле (devices.lost_*), ставится в DeviceService (V66).
    @Mapping(target = "lostMode", ignore = true)
    @Mapping(target = "applications", ignore = true)
    @Mapping(target = "applicationSettings", ignore = true)
    @Mapping(target = "files", ignore = true)
    @Mapping(target = "actions", ignore = true)
    @Mapping(target = "caCertificates", ignore = true)
    @Mapping(target = "apnSettings", ignore = true)
    @Mapping(target = "apnOverrideEnabled",
            expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getApnOverrideEnabled()))")
    // Порог точности фикса — глобальная настройка (app_settings), ставится в DeviceService.
    @Mapping(target = "maxLocationAccuracyM", ignore = true)
    // Настройки сэмплинга геолокации — тоже глобальные (app_settings), ставятся в DeviceService.
    @Mapping(target = "locationIntervalSec", ignore = true)
    @Mapping(target = "locationMinDistanceM", ignore = true)
    @Mapping(target = "gpsOnly", ignore = true)
    @Mapping(target = "locationFreezeWhenStill", ignore = true)
    @Mapping(target = "locationStillnessSeconds", ignore = true)
    // SUPL-релей (A-GPS в закрытой сети) — тоже глобальная настройка (app_settings, LocationSettingsService.applyTo).
    @Mapping(target = "suplEnabled", ignore = true)
    @Mapping(target = "suplHost", ignore = true)
    @Mapping(target = "suplPort", ignore = true)
    ServerConfig toServerConfig(Configuration config);
}
