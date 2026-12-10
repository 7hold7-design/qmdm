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
 * Тесты нормализации Bluetooth allowlist (V43) в {@link ConfigurationService}.
 *
 * <p>Связка с {@code BluetoothAllowlist}: недоверенный ввод из панели нормализуется перед
 * сохранением ({@code 04-security-mdm.md} §2). Подробные правила формата — {@code BluetoothAllowlistTest}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConfigurationServiceBluetoothTest {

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

    private ConfigurationResponse create(ConfigurationRequest request) {
        request.setName("test-config");
        return service.createConfiguration(request);
    }

    @Test
    @DisplayName("Список нормализуется: метка|MAC, верхний регистр, отсев невалидных")
    void allowlistNormalized() {
        ConfigurationRequest request = new ConfigurationRequest();
        request.setBluetoothAllowedDevices("Сканер|aa:bb:cc:dd:ee:ff\nбитый|x\nПринтер|11:22:33:44:55:66");
        ConfigurationResponse response = create(request);
        assertEquals("Сканер|AA:BB:CC:DD:EE:FF\nПринтер|11:22:33:44:55:66",
                response.getBluetoothAllowedDevices());
    }

    @Test
    @DisplayName("Только невалидные/пусто => null")
    void allowlistEmpty() {
        ConfigurationRequest r1 = new ConfigurationRequest();
        r1.setBluetoothAllowedDevices("битый|x");
        assertNull(create(r1).getBluetoothAllowedDevices());

        ConfigurationRequest r2 = new ConfigurationRequest();
        r2.setBluetoothAllowedDevices("   ");
        assertNull(create(r2).getBluetoothAllowedDevices());
    }

    @Test
    @DisplayName("Флаг режима: TRUE сохраняется, null/отсутствие => false")
    void enforceFlag() {
        ConfigurationRequest on = new ConfigurationRequest();
        on.setBluetoothEnforceAllowlist(Boolean.TRUE);
        assertEquals(Boolean.TRUE, create(on).getBluetoothEnforceAllowlist());

        ConfigurationRequest off = new ConfigurationRequest();
        off.setBluetoothEnforceAllowlist(null);
        assertEquals(Boolean.FALSE, create(off).getBluetoothEnforceAllowlist());
    }
}
