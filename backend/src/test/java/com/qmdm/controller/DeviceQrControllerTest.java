package com.qmdm.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.model.Application;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ApplicationRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.provisioning.QrProvisioningService;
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

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Тесты QR-кода развёртывания ({@link DeviceQrController}).
 *
 * <p><b>Что защищают.</b> QR — единственная точка, где администратор «выдаёт» устройству
 * адрес сервера и идентификатор. Если контракт ключей расходится с клиентом
 * ({@code Const.QR_*_ATTR}), устройство сканирует код и молча ничего не получает
 * (дефект, найденный на реальном развёртывании: сервер клал {@code mdmServerUrl},
 * а клиент читает {@code kz.qurity.mdm.*}). Тесты фиксируют:
 * <ul>
 *   <li>в bundle уходят <b>клиентские</b> ключи {@code kz.qurity.mdm.BASE_URL} и
 *       {@code kz.qurity.mdm.DEVICE_ID};</li>
 *   <li>отсутствие APK DPC — <b>явная ошибка</b> (409), а не молчаливый QR без ссылки;</li>
 *   <li>устаревший компонент из конфигурации (чужой пакет) <b>не</b> попадает в QR.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeviceQrControllerTest {

    @Mock private DeviceRepository deviceRepository;
    @Mock private ConfigurationRepository configurationRepository;
    @Mock private ApplicationRepository applicationRepository;

    private QrProvisioningService qrService;
    private DeviceQrController controller;

    @BeforeEach
    void setUp() {
        // Сборка payload живёт в QrProvisioningService (общий с групповым QR) — поля-настройки
        // теперь у него; контроллер лишь находит сущности и делегирует.
        qrService = new QrProvisioningService(applicationRepository, new ObjectMapper());
        ReflectionTestUtils.setField(qrService, "serverUrl", "https://mdm.example");
        ReflectionTestUtils.setField(qrService, "dpcPackage", "kz.qurity.mdm.launcher");
        ReflectionTestUtils.setField(qrService, "dpcComponent", "");
        ReflectionTestUtils.setField(qrService, "dpcSignatureChecksum", "");
        ReflectionTestUtils.setField(qrService, "dpcApkUrlOverride", "");
        ReflectionTestUtils.setField(qrService, "skipEncryption", false);
        ReflectionTestUtils.setField(qrService, "leaveAllSystemAppsEnabled", true);
        ReflectionTestUtils.setField(qrService, "includeWifi", true);
        controller = new DeviceQrController(deviceRepository, configurationRepository, qrService);
    }

    private void givenDevice(Device device) {
        when(deviceRepository.findByDeviceId(device.getDeviceId())).thenReturn(Optional.of(device));
    }

    private static Device device(String id, String configId) {
        Device d = new Device();
        d.setDeviceId(id);
        d.setConfigurationId(configId);
        return d;
    }

    private static Application dpcApp() {
        Application app = new Application();
        app.setPkg("kz.qurity.mdm.launcher");
        app.setApkUrl("https://mdm.example/files/apk/dpc.apk");
        app.setSignatureChecksum("CHECKSUM123");
        return app;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> adminExtras(Map<String, String> response) throws Exception {
        Map<String, Object> payload = new ObjectMapper().readValue(response.get("payload"), Map.class);
        return (Map<String, Object>) payload.get("android.app.extra.PROVISIONING_ADMIN_EXTRAS_BUNDLE");
    }

    /** Значение {@code PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME} из payload. */
    private static String componentName(Map<String, String> response) throws Exception {
        return String.valueOf(new ObjectMapper().readValue(response.get("payload"), Map.class)
                .get("android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME"));
    }

    @Test
    @DisplayName("Bundle несёт КЛИЕНТСКИЕ ключи: BASE_URL и DEVICE_ID (иначе устройство их не увидит)")
    void bundleUsesClientKeys() throws Exception {
        givenDevice(device("test3", null));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));

        Map<String, Object> extras = adminExtras(controller.getDeviceQrPayload("test3").getBody());

        assertEquals("https://mdm.example", extras.get("kz.qurity.mdm.BASE_URL"));
        assertEquals("test3", extras.get("kz.qurity.mdm.DEVICE_ID"));
        // Обратная совместимость: прежний ключ тоже остаётся.
        assertEquals("https://mdm.example", extras.get("mdmServerUrl"));
    }

    @Test
    @DisplayName("Префикс проекта — пустой (backend слушает /rest без префикса)")
    void projectPrefixEmpty() throws Exception {
        givenDevice(device("test3", null));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));

        Map<String, Object> extras = adminExtras(controller.getDeviceQrPayload("test3").getBody());

        assertEquals("", extras.get("kz.qurity.mdm.SERVER_PROJECT"));
    }

    @Test
    @DisplayName("Нет APK DPC → 409 (а не молчаливый QR без ссылки на приложение)")
    void missingDpcApkFails() {
        givenDevice(device("test3", null));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.getDeviceQrPayload("test3"));

        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Компонент из конфигурации с ЧУЖИМ пакетом не попадает в QR "
            + "(берётся <pkg>/<pkg>.AdminReceiver в плоской форме)")
    void staleComponentIgnored() throws Exception {
        givenDevice(device("test3", "cfg-1"));
        Configuration config = new Configuration();
        config.setId("cfg-1");
        config.setMainApp("kz.qurity.mdm.launcher");
        // Устаревшее значение от прежней сборки (переименованный пакет).
        config.setEventreceivingcomponent("com.hmdm.launcher.AdminReceiver");
        when(configurationRepository.findById("cfg-1")).thenReturn(Optional.of(config));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));

        Map<String, String> body = controller.getDeviceQrPayload("test3").getBody();

        assertEquals("kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.AdminReceiver",
                componentName(body));
        assertFalse(body.get("payload").contains("com.hmdm.launcher.AdminReceiver"));
    }

    @Test
    @DisplayName("Всегда отдаётся ПЛОСКАЯ форма компонента (package/class) — "
            + "без слэша Android вернул бы null и провижининг упал")
    void componentNameAlwaysFlattened() throws Exception {
        givenDevice(device("test3", null));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));

        String value = componentName(controller.getDeviceQrPayload("test3").getBody());

        assertTrue(value.contains("/"), "компонент обязан быть в форме package/class: " + value);
        assertEquals("kz.qurity.mdm.launcher", value.substring(0, value.indexOf('/')));
        assertEquals("kz.qurity.mdm.launcher.AdminReceiver", value.substring(value.indexOf('/') + 1));
    }

    @Test
    @DisplayName("PACKAGE_NAME присутствует как страховка (иначе validateFields падает при пустом компоненте)")
    void packageNameProvidedAsFallback() throws Exception {
        givenDevice(device("test3", null));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));

        Map<String, String> body = controller.getDeviceQrPayload("test3").getBody();

        assertEquals("kz.qurity.mdm.launcher",
                new ObjectMapper().readValue(body.get("payload"), Map.class)
                        .get("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME"));
    }

    @Test
    @DisplayName("Компонент, заданный настройкой БЕЗ слэша, приводится к плоской форме")
    void bareComponentFromSettingsIsFlattened() throws Exception {
        ReflectionTestUtils.setField(qrService, "dpcComponent", "kz.qurity.mdm.launcher.AdminReceiver");
        givenDevice(device("test3", null));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));

        assertEquals("kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.AdminReceiver",
                componentName(controller.getDeviceQrPayload("test3").getBody()));
    }

    @Test
    @DisplayName("Компонент, заданный уже плоским, сохраняется без искажений")
    void flattenedComponentFromSettingsKept() throws Exception {
        ReflectionTestUtils.setField(qrService, "dpcComponent",
                "kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.CustomReceiver");
        givenDevice(device("test3", null));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));

        assertEquals("kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.CustomReceiver",
                componentName(controller.getDeviceQrPayload("test3").getBody()));
    }

    @Test
    @DisplayName("Согласованный компонент из конфигурации сохраняется (в плоской форме)")
    void matchingComponentKept() throws Exception {
        givenDevice(device("test3", "cfg-1"));
        Configuration config = new Configuration();
        config.setId("cfg-1");
        config.setMainApp("kz.qurity.mdm.launcher");
        config.setEventreceivingcomponent("kz.qurity.mdm.launcher.MyReceiver");
        when(configurationRepository.findById("cfg-1")).thenReturn(Optional.of(config));
        when(applicationRepository.findByPkg("kz.qurity.mdm.launcher")).thenReturn(Optional.of(dpcApp()));

        assertEquals("kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.MyReceiver",
                componentName(controller.getDeviceQrPayload("test3").getBody()));
    }
}
