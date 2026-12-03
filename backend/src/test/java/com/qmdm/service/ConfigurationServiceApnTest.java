package com.qmdm.service;

import com.qmdm.dto.ConfigurationApnRequest;
import com.qmdm.dto.ConfigurationRequest;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApn;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты нормализации точек доступа (APN) — миграция V39.
 *
 * <p>APN приходит из панели, то есть это <b>недоверенный ввод</b> ({@code 04-security-mdm.md} §2):
 * значение уходит в системную запись телефонии на устройстве, поэтому проверки на сервере
 * обязаны отсеять всё, что может быть неверно понято платформой (диапазоны, форматы, маски).
 *
 * <p>Отдельно проверяется, что нормализация <b>никогда не отдаёт {@code null}</b> для колонок
 * {@code NOT NULL} ({@code auth_type}, {@code apn_types}, {@code protocol},
 * {@code roaming_protocol}, {@code carrier_enabled}): {@code DEFAULT} в схеме не спасает —
 * Hibernate передаёт значение в явном виде, и {@code null} привёл бы к нарушению констрейнта
 * на сохранении конфигурации.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConfigurationServiceApnTest {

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
    }

    private void saveApns(ConfigurationApnRequest... apns) {
        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("apn-config");
        request.setApnSettings(Arrays.asList(apns));
        service.createConfiguration(request);
    }

    @SuppressWarnings("unchecked")
    private List<ConfigurationApn> capturedApns() {
        ArgumentCaptor<List<ConfigurationApn>> captor = ArgumentCaptor.forClass(List.class);
        verify(configurationApnRepository).saveAll(captor.capture());
        return captor.getValue();
    }

    private static ConfigurationApnRequest apn(String entryName, String apnName) {
        ConfigurationApnRequest request = new ConfigurationApnRequest();
        request.setEntryName(entryName);
        request.setApn(apnName);
        return request;
    }

    @Test
    @DisplayName("Запись без имени и без точки доступа не сохраняется")
    void entryWithoutNameAndAccessPointIsSkipped() {
        saveApns(apn(null, null), apn("   ", "  "));
        verify(configurationApnRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("Запись с одним заполненным полем сохраняется (админ увидит свои данные в панели)")
    void entryWithSingleFieldIsKept() {
        // Сервер не «теряет» недозаполненную строку: клиент применит её только когда
        // заполнены оба поля и напишет предупреждение (ApnPolicy.isApplicable).
        saveApns(apn("MTS", null));
        assertEquals(1, capturedApns().size());
    }

    @Test
    @DisplayName("Дубликаты по имени схлопываются без учёта регистра")
    void duplicateEntryNamesAreCollapsed() {
        // Два APN с одним именем нельзя различить ни в панели, ни на устройстве:
        // применяется первая запись.
        saveApns(apn("MTS Internet", "internet.mts.ru"), apn("mts internet", "other.apn"));
        List<ConfigurationApn> saved = capturedApns();
        assertEquals(1, saved.size());
        assertEquals("internet.mts.ru", saved.get(0).getApn());
    }

    @Test
    @DisplayName("Некорректные MCC/MNC отбрасываются (null), а не достраиваются")
    void invalidMccAndMncAreDropped() {
        ConfigurationApnRequest request = apn("MTS", "internet.mts.ru");
        request.setMcc("40a");
        request.setMnc("4");
        saveApns(request);
        ConfigurationApn saved = capturedApns().get(0);
        assertNull(saved.getMcc());
        assertNull(saved.getMnc());
    }

    @Test
    @DisplayName("Числовые поля вне диапазона приводятся к безопасным значениям")
    void outOfRangeNumbersAreNormalized() {
        ConfigurationApnRequest request = apn("MTS", "internet.mts.ru");
        request.setAuthType(9);
        request.setProtocol(7);
        request.setRoamingProtocol(null);
        request.setApnTypes(0);
        request.setNetworkTypeBitmask(0);
        request.setProxyPort(70000);
        request.setMtuV4(0);
        request.setCarrierEnabled(null);
        saveApns(request);

        ConfigurationApn saved = capturedApns().get(0);
        // Колонки auth_type/protocol/roaming_protocol/apn_types/carrier_enabled — NOT NULL:
        // null здесь означал бы нарушение констрейнта при сохранении.
        assertEquals(0, saved.getAuthType().intValue());
        assertEquals(0, saved.getProtocol().intValue());
        assertEquals(0, saved.getRoamingProtocol().intValue());
        assertEquals(1, saved.getApnTypes().intValue());
        assertEquals(Boolean.TRUE, saved.getCarrierEnabled());
        assertNull(saved.getNetworkTypeBitmask());
        assertNull(saved.getProxyPort());
        assertNull(saved.getMtuV4());
    }

    @Test
    @DisplayName("Пароль не обрезается по пробелам: это значение, а не текст")
    void passwordKeepsSpaces() {
        ConfigurationApnRequest request = apn("MTS", "internet.mts.ru");
        request.setPassword("  s3cret  ");
        saveApns(request);
        assertEquals("  s3cret  ", capturedApns().get(0).getPassword());
    }

    @Test
    @DisplayName("Полностью заполненная запись переносится без изменений")
    void validEntryIsFullyMapped() {
        ConfigurationApnRequest request = apn("MTS Internet", "internet.mts.ru");
        request.setMcc("401");
        request.setMnc("01");
        request.setAuthType(1);
        request.setUser("mts");
        request.setProxyHost("proxy.example.com");
        request.setProxyPort(8080);
        request.setMmsc("http://mmsc.example.com");
        request.setMmsProxyHost("mmsproxy.example.com");
        request.setMmsProxyPort(8081);
        request.setApnTypes(3);
        request.setProtocol(2);
        request.setRoamingProtocol(1);
        request.setNetworkTypeBitmask(1);
        request.setCarrierEnabled(false);
        request.setMtuV4(1500);
        request.setMtuV6(1400);
        saveApns(request);

        ConfigurationApn saved = capturedApns().get(0);
        assertEquals("MTS Internet", saved.getEntryName());
        assertEquals("internet.mts.ru", saved.getApn());
        assertEquals("401", saved.getMcc());
        assertEquals("01", saved.getMnc());
        assertEquals(1, saved.getAuthType().intValue());
        assertEquals("mts", saved.getUser());
        assertEquals("proxy.example.com", saved.getProxyHost());
        assertEquals(8080, saved.getProxyPort().intValue());
        assertEquals("http://mmsc.example.com", saved.getMmsc());
        assertEquals("mmsproxy.example.com", saved.getMmsProxyHost());
        assertEquals(8081, saved.getMmsProxyPort().intValue());
        assertEquals(3, saved.getApnTypes().intValue());
        assertEquals(2, saved.getProtocol().intValue());
        assertEquals(1, saved.getRoamingProtocol().intValue());
        assertEquals(1, saved.getNetworkTypeBitmask().intValue());
        assertEquals(Boolean.FALSE, saved.getCarrierEnabled());
        assertEquals(1500, saved.getMtuV4().intValue());
        assertEquals(1400, saved.getMtuV6().intValue());
        assertNotNull(saved.getLastUpdate());
    }

    @Test
    @DisplayName("Количество точек доступа ограничено (защита от залива БД)")
    void entryLimitIsEnforced() {
        List<ConfigurationApnRequest> requests = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            requests.add(apn("apn-" + i, "internet.example.com"));
        }
        saveApns(requests.toArray(new ConfigurationApnRequest[0]));
        assertEquals(20, capturedApns().size());
    }
}
