package com.qmdm.service;

import com.qmdm.dto.ConfigurationRequest;
import com.qmdm.dto.ConfigurationResponse;
import com.qmdm.model.Configuration;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.ApplicationRepository;
import com.qmdm.repository.ApplicationVersionRepository;
import com.qmdm.repository.ConfigurationActionRepository;
import com.qmdm.repository.ConfigurationApnRepository;
import com.qmdm.repository.ConfigurationApplicationRepository;
import com.qmdm.repository.ConfigurationApplicationSettingRepository;
import com.qmdm.repository.ConfigurationCertificateRepository;
import com.qmdm.repository.ConfigurationFileRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.LoggingRuleRepository;
import com.qmdm.repository.ManagedCertificateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Тесты нормализации {@code restrictions} в {@link ConfigurationService}.
 *
 * <p>Проверяется связка с {@code RestrictionCatalog}: недоверенный CSV из панели
 * нормализуется перед сохранением ({@code 04-security-mdm.md} §2). Подробные правила
 * каталога — {@code RestrictionCatalogTest}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConfigurationServiceRestrictionTest {

    @Mock private ConfigurationRepository configurationRepository;
    @Mock private ConfigurationApplicationRepository configurationApplicationRepository;
    @Mock private ConfigurationApplicationSettingRepository configurationApplicationSettingRepository;
    @Mock private ConfigurationFileRepository configurationFileRepository;
    @Mock private ConfigurationActionRepository configurationActionRepository;
    @Mock private ConfigurationApnRepository configurationApnRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private ApplicationVersionRepository applicationVersionRepository;
    @Mock private LoggingRuleRepository loggingRuleRepository;
    @Mock private DeviceRepository deviceRepository;
    @Mock private MqttPublisher mqttPublisher;
    @Mock private ComplianceService complianceService;
    @Mock private ManagedCertificateRepository certificateRepository;
    @Mock private ConfigurationCertificateRepository configurationCertificateRepository;

    @InjectMocks
    private ConfigurationService service;

    @BeforeEach
    void setUp() {
        when(configurationRepository.save(any(Configuration.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(configurationCertificateRepository.findByConfigurationId(anyString()))
                .thenReturn(java.util.Collections.emptyList());
    }

    private String createAndGetRestrictions(String rawRestrictions) {
        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setRestrictions(rawRestrictions);
        ConfigurationResponse response = service.createConfiguration(request);
        return response.getRestrictions();
    }

    @Test
    @DisplayName("Известные значения нормализуются и сохраняются")
    void knownValuesNormalized() {
        assertEquals("no_config_wifi,no_install_apps",
                createAndGetRestrictions(" no_config_wifi , no_install_apps "));
    }

    @Test
    @DisplayName("Well-formed значение вне каталога сохраняется (панель «Дополнительно»)")
    void wellFormedUnknownKept() {
        assertEquals("no_add_user,no_config_wif",
                createAndGetRestrictions("no_add_user,no_config_wif"));
    }

    @Test
    @DisplayName("Невалидный формат отбрасывается; только невалидные/null => null")
    void malformedDropped() {
        assertEquals("no_add_user", createAndGetRestrictions("no_add_user,no-config-wifi,1bad"));
        assertNull(createAndGetRestrictions("no-config-wifi,1bad"));
        assertNull(createAndGetRestrictions(null));
        assertNull(createAndGetRestrictions("   "));
    }

    private ConfigurationResponse createAndGet(String rawRestrictions) {
        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setRestrictions(rawRestrictions);
        return service.createConfiguration(request);
    }

    @Test
    @DisplayName("usbStorage выводится из restrictions (V42): любое USB-ограничение => TRUE")
    void usbStorageDerivedFromRestrictions() {
        // Одно из двух — TRUE
        assertEquals(Boolean.TRUE, createAndGet("no_usb_file_transfer").getUsbStorage());
        assertEquals(Boolean.TRUE, createAndGet("no_physical_media").getUsbStorage());
        // Оба — TRUE
        assertEquals(Boolean.TRUE,
                createAndGet("no_usb_file_transfer,no_physical_media").getUsbStorage());
        // Ни одного — FALSE
        assertEquals(Boolean.FALSE, createAndGet("no_install_apps").getUsbStorage());
        assertEquals(Boolean.FALSE, createAndGet(null).getUsbStorage());
    }

    @Test
    @DisplayName("usbStorage запроса игнорируется: источник истины — restrictions")
    void usbStorageRequestValueIgnored() {
        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setRestrictions("disallow_camera_toggle");
        request.setUsbStorage(Boolean.TRUE); // устаревшее поле из старого клиента панели
        ConfigurationResponse response = service.createConfiguration(request);
        assertEquals(Boolean.FALSE, response.getUsbStorage(),
                "usbStorage должен вычисляться из restrictions, а не из тела запроса");
    }
}
