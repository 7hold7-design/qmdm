package com.qmdm.service.provisioning;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.hmdm.ApnSettings;
import com.qmdm.model.Application;
import com.qmdm.model.Configuration;
import com.qmdm.repository.ApplicationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Тесты сборки payload QR-кода развёртывания ({@link QrProvisioningService}).
 *
 * <p><b>Что защищают.</b> Контракт ключей {@code PROVISIONING_ADMIN_EXTRAS_BUNDLE} с клиентом
 * ({@code Const.QR_*_ATTR}): групповой QR обязан нести путь группы ({@code kz.qurity.mdm.GROUP})
 * и <b>не</b> нести {@code DEVICE_ID} (иначе теряется смысл «одного кода на группу»), а
 * отсутствие APK DPC обязано быть явной ошибкой (409), а не QR без ссылки на приложение.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QrProvisioningServiceTest {

    @Mock private ApplicationRepository applicationRepository;

    private QrProvisioningService service;

    @BeforeEach
    void setUp() {
        service = new QrProvisioningService(applicationRepository, new ObjectMapper());
        ReflectionTestUtils.setField(service, "serverUrl", "https://mdm.example");
        ReflectionTestUtils.setField(service, "dpcPackage", "kz.qurity.mdm.launcher");
        ReflectionTestUtils.setField(service, "dpcComponent", "");
        ReflectionTestUtils.setField(service, "dpcSignatureChecksum", "");
        ReflectionTestUtils.setField(service, "dpcApkUrlOverride", "");
        ReflectionTestUtils.setField(service, "skipEncryption", false);
        ReflectionTestUtils.setField(service, "leaveAllSystemAppsEnabled", true);
        ReflectionTestUtils.setField(service, "includeWifi", true);
    }

    private static Application dpcApp() {
        Application app = new Application();
        app.setPkg("kz.qurity.mdm.launcher");
        app.setApkUrl("https://mdm.example/files/apk/dpc.apk");
        app.setSignatureChecksum("CHECKSUM123");
        return app;
    }

    private void givenDpcApp() {
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> adminExtras(String payload) throws Exception {
        Map<String, Object> parsed = new ObjectMapper().readValue(payload, Map.class);
        return (Map<String, Object>) parsed.get("android.app.extra.PROVISIONING_ADMIN_EXTRAS_BUNDLE");
    }

    /** Переопределения генератора без Wi-Fi и без выбора ID (позиционный конструктор — длинный). */
    private static QrProvisioningService.Overrides overrides(String apkUrl, String checksum,
                                                            Map<String, String> extras) {
        return new QrProvisioningService.Overrides(apkUrl, checksum, null, null, null, null, extras,
                null, null, null);
    }

    /** Переопределения генератора только с Wi-Fi. */
    private static QrProvisioningService.Overrides wifiOverrides(String ssid, String password,
                                                                String security) {
        return new QrProvisioningService.Overrides(null, null, ssid, password, security, null, null,
                null, null, null);
    }

    /** Переопределения генератора только с выбором идентификатора устройства. */
    private static QrProvisioningService.Overrides deviceIdUseOverrides(String deviceIdUse) {
        return new QrProvisioningService.Overrides(null, null, null, null, null, deviceIdUse, null,
                null, null, null);
    }

    /** Переопределения с APN, заданным вручную в генераторе. */
    private static QrProvisioningService.Overrides apnOverrides(List<ApnSettings> apns) {
        return new QrProvisioningService.Overrides(null, null, null, null, null, null, null,
                apns, "MANUAL", null);
    }

    /** Переопределения с роумингом для bootstrap (нужен, когда APN работает только в роуминге). */
    private static QrProvisioningService.Overrides roamingOverrides(Boolean allowDataRoaming) {
        return new QrProvisioningService.Overrides(null, null, null, null, null, null, null,
                null, null, allowDataRoaming);
    }

    @Test
    @DisplayName("Групповой QR несёт путь группы и НЕ несёт DEVICE_ID (один код на группу)")
    void groupPayloadCarriesGroupPathWithoutDeviceId() throws Exception {
        givenDpcApp();

        Map<String, Object> extras = adminExtras(
                service.buildGroupPayload("My Company/Sales Devices", null, null));

        assertEquals("My Company/Sales Devices", extras.get("kz.qurity.mdm.GROUP"));
        assertNull(extras.get("kz.qurity.mdm.DEVICE_ID"));
        assertEquals("https://mdm.example", extras.get("kz.qurity.mdm.BASE_URL"));
        assertEquals("", extras.get("kz.qurity.mdm.SERVER_PROJECT"));
    }

    @Test
    @DisplayName("Групповой QR несёт имя конфигурации (kz.qurity.mdm.CONFIG)")
    void groupPayloadCarriesConfigurationName() throws Exception {
        givenDpcApp();

        Map<String, Object> extras = adminExtras(
                service.buildGroupPayload("My Company", "test3", null));

        assertEquals("test3", extras.get("kz.qurity.mdm.CONFIG"));
    }

    @Test
    @DisplayName("QR устройства несёт DEVICE_ID и НЕ несёт GROUP (обратная совместимость)")
    void devicePayloadCarriesDeviceId() throws Exception {
        givenDpcApp();

        Map<String, Object> extras = adminExtras(service.buildDevicePayload("test3", null));

        assertEquals("test3", extras.get("kz.qurity.mdm.DEVICE_ID"));
        assertNull(extras.get("kz.qurity.mdm.GROUP"));
    }

    @Test
    @DisplayName("Нет APK DPC → 409 (а не молчаливый QR без ссылки на приложение)")
    void missingDpcApkFails() {
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.buildGroupPayload("My Company", null, null));

        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Payload всегда содержит URL APK DPC и плоскую форму компонента")
    void payloadHasApkUrlAndFlattenedComponent() throws Exception {
        givenDpcApp();

        Map<String, Object> parsed = new ObjectMapper().readValue(
                service.buildGroupPayload("My Company", null, null), Map.class);

        assertEquals("https://mdm.example/files/apk/dpc.apk",
                parsed.get("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION"));
        assertFalse(String.valueOf(parsed.get(
                "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME")).isEmpty());
        assertEquals("kz.qurity.mdm.launcher",
                parsed.get("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME"));
    }

    @Test
    @DisplayName("Ручной download location используется даже без APK в каталоге (нет 409)")
    void manualDownloadLocationOverrides() throws Exception {
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.empty());

        Map<String, Object> parsed = new ObjectMapper().readValue(
                service.buildGroupQr("My Company", null, null,
                        overrides("https://cdn.example/launcher.apk", "MANUALCHECKSUM", null)).payload(), Map.class);

        assertEquals("https://cdn.example/launcher.apk",
                parsed.get("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION"));
    }

    @Test
    @DisplayName("Ручной signature checksum попадает в payload")
    void manualSignatureChecksumOverrides() throws Exception {
        givenDpcApp();

        Map<String, Object> parsed = new ObjectMapper().readValue(
                service.buildGroupQr("My Company", null, null,
                        overrides(null, "MANUALCHECKSUM", null)).payload(), Map.class);

        assertEquals("MANUALCHECKSUM",
                parsed.get("android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM"));
    }

    @Test
    @DisplayName("extraBundle добавляется в ADMIN_EXTRAS_BUNDLE")
    void extraBundleMerged() throws Exception {
        givenDpcApp();

        Map<String, Object> extras = adminExtras(
                service.buildGroupQr("My Company", null, null,
                        overrides(null, null,
                                Map.of("kz.qurity.mdm.OPEN_WIFI", "true", "custom.key", "v"))).payload());

        assertEquals("true", extras.get("kz.qurity.mdm.OPEN_WIFI"));
        assertEquals("v", extras.get("custom.key"));
    }

    @Test
    @DisplayName("Зарезервированный ключ extraBundle НЕ подменяет адрес сервера/группу")
    void reservedExtraKeysIgnored() throws Exception {
        givenDpcApp();

        Map<String, Object> extras = adminExtras(
                service.buildGroupQr("My Company", null, null,
                        overrides(null, null,
                                Map.of("kz.qurity.mdm.BASE_URL", "https://evil.example",
                                        "kz.qurity.mdm.GROUP", "Hacked"))).payload());

        assertEquals("https://mdm.example", extras.get("kz.qurity.mdm.BASE_URL"));
        assertEquals("My Company", extras.get("kz.qurity.mdm.GROUP"));
    }

    @Test
    @DisplayName("BuiltPayload отдаёт фактически применённые downloadLocation/checksum")
    void builtPayloadExposesResolvedValues() {
        givenDpcApp();

        QrProvisioningService.BuiltPayload built = service.buildGroupQr(
                "My Company", null, null,
                overrides("https://cdn.example/x.apk", "CHK", null));

        assertEquals("https://cdn.example/x.apk", built.downloadLocation());
        assertEquals("CHK", built.signatureChecksum());
    }

    private static Configuration wifiConfig(String ssid, String security, String password) {
        Configuration config = new Configuration();
        config.setName("wifi-cfg");
        config.setWifiSsid(ssid);
        config.setWifiSecurity(security);
        config.setWifiPassword(password);
        return config;
    }

    @Test
    @DisplayName("Wi-Fi из генератора имеет приоритет над Wi-Fi конфигурации")
    void manualWifiOverridesConfiguration() throws Exception {
        givenDpcApp();

        Map<String, Object> parsed = new ObjectMapper().readValue(
                service.buildGroupQr("My Company", null,
                        wifiConfig("ConfigNet", "WPA", "configPass"),
                        wifiOverrides("ManualNet", "manualPass", "WPA2")).payload(), Map.class);

        assertEquals("ManualNet", parsed.get("android.app.extra.PROVISIONING_WIFI_SSID"));
        assertEquals("WPA", parsed.get("android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE"));
        assertEquals("manualPass", parsed.get("android.app.extra.PROVISIONING_WIFI_PASSWORD"));
    }

    @Test
    @DisplayName("Без ручного Wi-Fi берётся Wi-Fi конфигурации (пароль передаётся)")
    void wifiFromConfigurationUsedWhenNoOverride() throws Exception {
        givenDpcApp();

        Map<String, Object> parsed = new ObjectMapper().readValue(
                service.buildGroupQr("My Company", null,
                        wifiConfig("ConfigNet", "WPA", "configPass"),
                        QrProvisioningService.Overrides.NONE).payload(), Map.class);

        assertEquals("ConfigNet", parsed.get("android.app.extra.PROVISIONING_WIFI_SSID"));
        assertEquals("configPass", parsed.get("android.app.extra.PROVISIONING_WIFI_PASSWORD"));
    }

    @Test
    @DisplayName("Открытая сеть (NONE): SSID есть, пароль НЕ передаётся")
    void openNetworkDropsPassword() throws Exception {
        givenDpcApp();

        Map<String, Object> parsed = new ObjectMapper().readValue(
                service.buildGroupQr("My Company", null, null,
                        wifiOverrides("OpenNet", "mustNotAppear", "NONE")).payload(), Map.class);

        assertEquals("OpenNet", parsed.get("android.app.extra.PROVISIONING_WIFI_SSID"));
        assertEquals("NONE", parsed.get("android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE"));
        assertNull(parsed.get("android.app.extra.PROVISIONING_WIFI_PASSWORD"));
    }

    @Test
    @DisplayName("BuiltPayload отдаёт фактический Wi-Fi (SSID и тип защиты)")
    void builtPayloadExposesWifi() {
        givenDpcApp();

        QrProvisioningService.BuiltPayload built = service.buildGroupQr("My Company", null, null,
                wifiOverrides("Net", "p", "EAP"));

        assertEquals("Net", built.wifiSsid());
        assertEquals("EAP", built.wifiSecurity());
    }

    @Test
    @DisplayName("Групповой QR несёт DEVICE_ID_USE=serial по умолчанию (иначе клиент спросит ID)")
    void groupQrCarriesDeviceIdUseByDefault() throws Exception {
        givenDpcApp();

        QrProvisioningService.BuiltPayload built = service.buildGroupQr(
                "My Company", null, null, QrProvisioningService.Overrides.NONE);

        assertEquals("serial", adminExtras(built.payload()).get("kz.qurity.mdm.DEVICE_ID_USE"));
        assertEquals("serial", built.deviceIdUse());
    }

    @Test
    @DisplayName("DEVICE_ID_USE=imei из панели сохраняется (нормализуется в нижний регистр)")
    void deviceIdUseFromPanelIsRespected() throws Exception {
        givenDpcApp();

        Map<String, Object> extras = adminExtras(service.buildGroupQr(
                "My Company", null, null, deviceIdUseOverrides("IMEI")).payload());

        assertEquals("imei", extras.get("kz.qurity.mdm.DEVICE_ID_USE"));
    }

    @Test
    @DisplayName("QR конкретного устройства DEVICE_ID_USE НЕ несёт (идентификатор задан явно)")
    void deviceQrHasNoDeviceIdUse() throws Exception {
        givenDpcApp();

        Map<String, Object> extras = adminExtras(service.buildDevicePayload("test3", null));

        assertEquals("test3", extras.get("kz.qurity.mdm.DEVICE_ID"));
        assertNull(extras.get("kz.qurity.mdm.DEVICE_ID_USE"));
    }

    @Test
    @DisplayName("DEVICE_ID_USE из extra bundle зарезервирован: отброшен и показан в ignoredExtraKeys")
    void deviceIdUseInExtraBundleIsReserved() {
        givenDpcApp();

        QrProvisioningService.BuiltPayload built = service.buildGroupQr("My Company", null, null,
                overrides(null, null, Map.of("kz.qurity.mdm.DEVICE_ID_USE", "imei")));

        assertEquals(List.of("kz.qurity.mdm.DEVICE_ID_USE"), built.ignoredExtraKeys());
        assertEquals(List.of(), built.extraKeys());
    }

    @Test
    @DisplayName("extraKeys/ignoredExtraKeys показывают, что реально попало в bundle (а что нет)")
    void extraKeysReportWhatLanded() {
        givenDpcApp();

        Map<String, String> extras = new LinkedHashMap<>();
        extras.put("custom.key", "v");
        extras.put("kz.qurity.mdm.DEVICE_ID", "Hacked");

        QrProvisioningService.BuiltPayload built = service.buildGroupQr(
                "My Company", null, null, overrides(null, null, extras));

        assertEquals(List.of("custom.key"), built.extraKeys());
        assertEquals(List.of("kz.qurity.mdm.DEVICE_ID"), built.ignoredExtraKeys());
    }

    @Test
    @DisplayName("APN из генератора уходит в kz.qurity.mdm.APN (JSON) — данные поднимутся до sync")
    void apnIsEmbeddedInQr() throws Exception {
        givenDpcApp();

        ApnSettings apn = new ApnSettings();
        apn.setEntryName("Qrity");
        apn.setApn("internet.qrity.kz");
        apn.setUser("user1");
        apn.setPassword("secret-pass");
        apn.setMcc("401");
        apn.setMnc("01");

        QrProvisioningService.BuiltPayload built = service.buildGroupQr(
                "My Company", null, null, apnOverrides(List.of(apn)));

        String json = String.valueOf(adminExtras(built.payload()).get("kz.qurity.mdm.APN"));
        assertTrue(json.contains("internet.qrity.kz"), json);
        assertTrue(json.contains("\"mcc\":\"401\""), json);
        assertEquals(List.of("Qrity"), built.apnNames());
        assertEquals("MANUAL", built.apnSource());
    }

    @Test
    @DisplayName("Без APN ключа в bundle нет; источник — NONE (обратная совместимость)")
    void noApnNoKey() throws Exception {
        givenDpcApp();

        QrProvisioningService.BuiltPayload built = service.buildGroupQr(
                "My Company", null, null, QrProvisioningService.Overrides.NONE);

        assertNull(adminExtras(built.payload()).get("kz.qurity.mdm.APN"));
        assertEquals("NONE", built.apnSource());
        assertEquals(List.of(), built.apnNames());
    }

    @Test
    @DisplayName("kz.qurity.mdm.APN зарезервирован: extra bundle его не подменяет")
    void apnKeyIsReserved() throws Exception {
        givenDpcApp();

        QrProvisioningService.BuiltPayload built = service.buildGroupQr("My Company", null, null,
                overrides(null, null, Map.of("kz.qurity.mdm.APN", "[]")));

        assertEquals(List.of("kz.qurity.mdm.APN"), built.ignoredExtraKeys());
        assertNull(adminExtras(built.payload()).get("kz.qurity.mdm.APN"));
    }
}
