package com.qmdm.service;

import com.qmdm.dto.ConfigurationResponse;
import com.qmdm.dto.DuplicateConfigurationRequest;
import com.qmdm.model.Application;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApplication;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Клонирование конфигурации: независимая копия настроек, приложений и политик
 * <b>без переноса привязанных устройств</b>.
 *
 * <p>Инварианты: копия получает НОВЫЙ id, все «плоские» поля совпадают с источником,
 * приложения пересозданы (не те же объекты), имя — из запроса или «&lt;имя&gt; (копия)»,
 * устройства не затрагиваются (push {@code configUpdated} не публикуется).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConfigurationServiceDuplicateTest {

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
    @Mock private DeviceService deviceService;
    @Mock private AuditService auditService;

    @InjectMocks
    private ConfigurationService service;

    private Configuration source;

    @BeforeEach
    void setUp() {
        source = new Configuration();
        source.setId("src-1");
        source.setName("Киоск-склад");
        source.setKioskMode(true);
        source.setMainApp("kz.qurity.mdm.launcher");
        source.setRestrictions("no_usb_file_transfer");
        source.setPassword("HASHED-PASSWORD");
        source.setVpnEnabled(true);
        source.setComplianceEnabled(true);

        when(configurationRepository.findById("src-1")).thenReturn(Optional.of(source));
        when(configurationRepository.save(any(Configuration.class))).thenAnswer(inv -> inv.getArgument(0));
        when(configurationApplicationRepository.findByConfigurationId(anyString()))
                .thenReturn(Collections.emptyList());
        when(configurationApplicationSettingRepository.findByConfigurationId(anyString()))
                .thenReturn(Collections.emptyList());
        when(configurationFileRepository.findByConfigurationId(anyString()))
                .thenReturn(Collections.emptyList());
        when(configurationActionRepository.findByConfigurationId(anyString()))
                .thenReturn(Collections.emptyList());
        when(configurationApnRepository.findByConfigurationId(anyString()))
                .thenReturn(Collections.emptyList());
        when(loggingRuleRepository.findByConfigurationId(anyString()))
                .thenReturn(Collections.emptyList());
        when(configurationCertificateRepository.findByConfigurationId(anyString()))
                .thenReturn(Collections.emptyList());
    }

    @Test
    @DisplayName("Копия сохраняет все настройки источника и не переносит устройства")
    void duplicateCopiesScalarFieldsWithoutDevices() {
        ConfigurationResponse response = service.duplicateConfiguration("src-1", null);

        assertEquals("Киоск-склад (копия)", response.getName());
        assertEquals(Boolean.TRUE, response.getKioskMode());
        assertEquals("kz.qurity.mdm.launcher", response.getMainApp());
        assertEquals("no_usb_file_transfer", response.getRestrictions());
        assertEquals(Boolean.TRUE, response.getVpnEnabled());
        assertEquals(Boolean.TRUE, response.getComplianceEnabled());

        // Устройства не затрагиваются: push и снятие приложений не вызываются.
        verify(mqttPublisher, never()).publishPushMessage(anyString(), any());
        verify(deviceService, never()).scheduleAppUninstallsForConfig(anyString(), any());
    }

    @Test
    @DisplayName("Явно заданное имя копии используется как есть")
    void duplicateUsesRequestedName() {
        DuplicateConfigurationRequest request = new DuplicateConfigurationRequest();
        request.setName("Новый склад");

        ConfigurationResponse response = service.duplicateConfiguration("src-1", request);

        assertEquals("Новый склад", response.getName());
    }

    @Test
    @DisplayName("Приложения источника пересоздаются как новые строки копии")
    void duplicateRecreatesApplicationBindings() {
        Application app = new Application();
        app.setId("app-A");
        ConfigurationApplication binding = new ConfigurationApplication();
        binding.setApplication(app);
        binding.setShowIcon(true);
        when(configurationApplicationRepository.findByConfigurationId("src-1"))
                .thenReturn(List.of(binding));

        service.duplicateConfiguration("src-1", null);

        ArgumentCaptor<ConfigurationApplication> captor =
                ArgumentCaptor.forClass(ConfigurationApplication.class);
        verify(configurationApplicationRepository).save(captor.capture());
        ConfigurationApplication saved = captor.getValue();
        // Новая строка ссылается на то же приложение (per-config настройки перенесены).
        assertEquals(app, saved.getApplication());
        assertEquals(Boolean.TRUE, saved.getShowIcon());
    }

    @Test
    @DisplayName("Источник не найден — 404")
    void duplicateMissingSourceThrows404() {
        when(configurationRepository.findById("missing")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.duplicateConfiguration("missing", null));

        assertEquals(404, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Пустое имя источника — «Копия конфигурации»")
    void duplicateEmptySourceNameUsesFallback() {
        source.setName(null);

        ConfigurationResponse response = service.duplicateConfiguration("src-1", null);

        assertEquals("Копия конфигурации", response.getName());
    }
}

