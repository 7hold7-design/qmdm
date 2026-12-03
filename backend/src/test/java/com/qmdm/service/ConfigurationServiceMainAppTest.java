package com.qmdm.service;

import com.qmdm.dto.ConfigurationRequest;
import com.qmdm.dto.ConfigurationResponse;
import com.qmdm.model.Configuration;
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
import com.qmdm.mqtt.MqttPublisher;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Тесты санитизации {@code mainApp} (недоверенный ввод из панели).
 *
 * <p>{@code mainApp} — packageId основного приложения киоска. Ожидаемые правила
 * (см. {@code ConfigurationService.sanitizeMainApp}):
 * <ul>
 *   <li>{@code null} / пустое / пробельное → {@code null};</li>
 *   <li>корректный packageId → сохраняется как есть (с обрезкой пробелов);</li>
 *   <li>некорректный формат → {@code null} (без исключения — защита от падения панели);</li>
 *   <li>длиннее 255 символов → обрезается, затем проверяется формат.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConfigurationServiceMainAppTest {

    @Mock private ConfigurationRepository configurationRepository;
    @Mock private ConfigurationApplicationRepository configurationApplicationRepository;
    @Mock private ConfigurationApplicationSettingRepository configurationApplicationSettingRepository;
    @Mock private ConfigurationFileRepository configurationFileRepository;
    @Mock private ConfigurationActionRepository configurationActionRepository;
    /** APN (V39): {@code toResponse} читает список точек доступа отдельным репозиторием. */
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
        // save() возвращает тот же объект, чтобы проверить санитизированное значение
        when(configurationRepository.save(any(Configuration.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        // G9: getCertificates() в toResponse обращается к привязкам; пустой список — валидно.
        when(configurationCertificateRepository.findByConfigurationId(anyString()))
                .thenReturn(java.util.Collections.emptyList());
    }

    private String createAndGetMainApp(String rawMainApp) {
        ConfigurationRequest request = new ConfigurationRequest();
        request.setName("test-config");
        request.setMainApp(rawMainApp);

        ConfigurationResponse response = service.createConfiguration(request);
        return response.getMainApp();
    }

    @Test
    @DisplayName("Корректный packageId сохраняется")
    void validPackageIdKept() {
        assertEquals("kz.qurity.mdm.launcher", createAndGetMainApp("kz.qurity.mdm.launcher"));
        assertEquals("com.example.app", createAndGetMainApp("com.example.app"));
    }

    @Test
    @DisplayName("Пробелы вокруг packageId обрезаются")
    void whitespaceTrimmed() {
        assertEquals("com.example.app", createAndGetMainApp("  com.example.app  "));
    }

    @Test
    @DisplayName("null / пустое / пробельное => null")
    void blankBecomesNull() {
        assertNull(createAndGetMainApp(null));
        assertNull(createAndGetMainApp(""));
        assertNull(createAndGetMainApp("   "));
    }

    @Test
    @DisplayName("Некорректный формат => null (без исключения)")
    void invalidFormatRejected() {
        assertNull(createAndGetMainApp("NotAPackage"));
        assertNull(createAndGetMainApp("com"));
        assertNull(createAndGetMainApp("com..example"));
        assertNull(createAndGetMainApp(".com.example"));
        // верхний регистр не допускается шаблоном
        assertNull(createAndGetMainApp("Com.Example.App"));
        // внедрение спецсимволов — не packageId
        assertNull(createAndGetMainApp("com.example; rm -rf /"));
    }

    @Test
    @DisplayName("Корректный packageId длиной ровно 255 символов не обрезается")
    void exactly255Kept() {
        // "com." + 251 сегмент-символ = 255; формат корректный → сохраняется как есть
        String pkg = "com." + "a".repeat(251);
        assertEquals(255, pkg.length());

        String result = createAndGetMainApp(pkg);
        assertNotNull(result);
        assertEquals(255, result.length());
        assertEquals(pkg, result);
    }

    @Test
    @DisplayName("Строка длиннее 255 символов обрезается, затем проверяется формат")
    void tooLongIsTruncated() {
        // 300 корректных символов: обрезка до 255 даёт валидный packageId
        String pkg = "com." + "a".repeat(296);
        assertEquals(300, pkg.length());

        String result = createAndGetMainApp(pkg);
        assertNotNull(result, "после обрезки формат остаётся корректным — значение сохраняется");
        assertEquals(255, result.length());
    }

    @Test
    @DisplayName("Обрезка до 255 может дать невалидный формат => null")
    void truncationCanInvalidate() {
        // 256 символов: 255-й символ — точка (обрезанная строка оканчивается на '.')
        String pkg = "com." + "a".repeat(250) + "." + "b";
        assertEquals(256, pkg.length());

        // После обрезки: "com." + 250 символов + "." — trailing dot не проходит шаблон
        assertNull(createAndGetMainApp(pkg));
    }

    @Test
    @DisplayName("Дефис в packageId не допускается (не Java-идентификатор)")
    void hyphenRejected() {
        assertNull(createAndGetMainApp("com.example-app"));
    }

    @Test
    @DisplayName("Одинарный сегмент (без точки) не является packageId")
    void singleSegmentRejected() {
        // Шаблон требует минимум одну точку: (\.[a-z][a-z0-9_]*)+
        assertNull(createAndGetMainApp("launcher"));
    }
}
