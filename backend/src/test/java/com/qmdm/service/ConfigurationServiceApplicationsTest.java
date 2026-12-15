package com.qmdm.service;

import com.qmdm.dto.ConfigurationApplicationRequest;
import com.qmdm.dto.ConfigurationRequest;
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

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Регрессия: удаление приложения из «Приложений конфигурации» обязано снимать привязку.
 *
 * <p><b>Дефект.</b> Список приложений обрабатывался «слиянием»: найденная привязка
 * обновлялась, новая добавлялась, но привязки, которых нет в запросе, <b>не удалялись</b>.
 * Строка оставалась в БД, поэтому приложение возвращалось в список после сохранения —
 * «удаление не работает». Незаметность объяснима: остальные коллекции
 * ({@code files}/{@code actions}/{@code loggingRules}/{@code applicationSettings}) делают
 * полную замену через {@code deleteByConfigurationId}, а у приложений такой строки не было.
 *
 * <p>Инвариант: список {@code applications} из запроса — полный. Всё, что было в БД и не
 * пришло в запросе, снимается.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConfigurationServiceApplicationsTest {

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

    private Configuration config;

    @BeforeEach
    void setUp() {
        config = new Configuration();
        config.setId("cfg-1");
        config.setName("test-config");

        when(configurationRepository.findById("cfg-1")).thenReturn(Optional.of(config));
        when(configurationRepository.save(any(Configuration.class))).thenAnswer(inv -> inv.getArgument(0));
        // toResponse() читает привязки CA; пустой список — валидно и не тянет сертификаты.
        when(configurationCertificateRepository.findByConfigurationId(anyString()))
                .thenReturn(Collections.emptyList());
        // Авто-снятие приложений (ADR-023): по умолчанию задач нет (устройств/пакетов нет).
        when(deviceService.scheduleAppUninstallsForConfig(anyString(), any())).thenReturn(List.of());
    }

    /** Привязка приложения заданного id (ключ карты в сервисе — {@code application.id}). */
    private static ConfigurationApplication binding(String applicationId) {
        Application app = new Application();
        app.setId(applicationId);
        ConfigurationApplication ca = new ConfigurationApplication();
        ca.setApplication(app);
        return ca;
    }

    private static ConfigurationApplicationRequest requestFor(String applicationId) {
        ConfigurationApplicationRequest req = new ConfigurationApplicationRequest();
        req.setApplicationId(applicationId);
        return req;
    }

    @SuppressWarnings("unchecked")
    private Collection<ConfigurationApplication> captureDeleted() {
        ArgumentCaptor<Collection<ConfigurationApplication>> captor =
                ArgumentCaptor.forClass(Collection.class);
        verify(configurationApplicationRepository).deleteAll(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Снятое приложение удаляется: его привязка не остаётся в БД")
    void removedApplicationBindingIsDeleted() {
        ConfigurationApplication kept = binding("app-A");
        ConfigurationApplication removed = binding("app-B");
        when(configurationApplicationRepository.findByConfigurationId("cfg-1"))
                .thenReturn(List.of(kept, removed));
        Application appA = new Application();
        appA.setId("app-A");
        when(applicationRepository.findById("app-A")).thenReturn(Optional.of(appA));

        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setApplications(List.of(requestFor("app-A")));

        service.updateConfiguration("cfg-1", request);

        Collection<ConfigurationApplication> deleted = captureDeleted();
        assertTrue(deleted.contains(removed), "снятая привязка должна удаляться");
        assertFalse(deleted.contains(kept), "оставшаяся привязка удаляться не должна");
    }

    @Test
    @DisplayName("Пустой список приложений снимает все привязки")
    void emptyListRemovesAllBindings() {
        ConfigurationApplication first = binding("app-A");
        ConfigurationApplication second = binding("app-B");
        when(configurationApplicationRepository.findByConfigurationId("cfg-1"))
                .thenReturn(List.of(first, second));

        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setApplications(List.of());

        service.updateConfiguration("cfg-1", request);

        Collection<ConfigurationApplication> deleted = captureDeleted();
        assertEquals(2, deleted.size(), "снимаются обе привязки");
        assertTrue(deleted.containsAll(List.of(first, second)));
    }

    @Test
    @DisplayName("Если снятых привязок нет, deleteAll не вызывается")
    void noDeleteWhenNothingRemoved() {
        ConfigurationApplication kept = binding("app-A");
        when(configurationApplicationRepository.findByConfigurationId("cfg-1"))
                .thenReturn(List.of(kept));
        Application appA = new Application();
        appA.setId("app-A");
        when(applicationRepository.findById("app-A")).thenReturn(Optional.of(appA));

        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setApplications(List.of(requestFor("app-A")));

        service.updateConfiguration("cfg-1", request);

        verify(configurationApplicationRepository, never()).deleteAll(any());
        // Нет удалённых приложений — команды UNINSTALL_APP не ставятся (ADR-023).
        verify(deviceService, never()).scheduleAppUninstallsForConfig(anyString(), any());
    }

    @Test
    @DisplayName("Удаление приложения ставит UNINSTALL_APP устройствам конфигурации (ADR-023)")
    void removedApplicationSchedulesUninstall() {
        ConfigurationApplication removed = binding("app-B");
        removed.getApplication().setPkg("com.example.b");
        when(configurationApplicationRepository.findByConfigurationId("cfg-1"))
                .thenReturn(List.of(removed));

        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setApplications(List.of());

        service.updateConfiguration("cfg-1", request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> pkgs = ArgumentCaptor.forClass(Collection.class);
        verify(deviceService).scheduleAppUninstallsForConfig(eq("cfg-1"), pkgs.capture());
        assertTrue(pkgs.getValue().contains("com.example.b"),
                "удалённый пакет должен попасть в команды на снятие");
    }

    @Test
    @DisplayName("Системное приложение при удалении из списка не ставится на снятие")
    void removedSystemApplicationIsNotScheduled() {
        ConfigurationApplication removed = binding("sys-1");
        removed.getApplication().setPkg("com.android.systemui");
        removed.getApplication().setSystemApp(true);
        when(configurationApplicationRepository.findByConfigurationId("cfg-1"))
                .thenReturn(List.of(removed));

        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setApplications(List.of());

        service.updateConfiguration("cfg-1", request);

        verify(deviceService, never()).scheduleAppUninstallsForConfig(anyString(), any());
    }
}
