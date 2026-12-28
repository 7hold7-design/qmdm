package com.qmdm.service.bundle;

import com.qmdm.dto.bundle.AppBundleItemRequest;
import com.qmdm.dto.bundle.AppBundleRequest;
import com.qmdm.dto.bundle.ApplyBundleRequest;
import com.qmdm.dto.bundle.ApplyBundleResult;
import com.qmdm.model.AppBundle;
import com.qmdm.model.AppBundleItem;
import com.qmdm.model.Application;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApplication;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.AppBundleRepository;
import com.qmdm.repository.ApplicationRepository;
import com.qmdm.repository.ApplicationVersionRepository;
import com.qmdm.repository.ConfigurationApplicationRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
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
 * Тесты пакетов приложений ({@link AppBundleService}).
 *
 * <p>Проверяются: конфликт имён (409), применение в режимах ADD/REPLACE, пропуск идентичных
 * элементов, отказ на пустом пакете и валидация недоверенного ввода (несуществующее приложение).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AppBundleServiceTest {

    @Mock private AppBundleRepository bundleRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private ApplicationVersionRepository applicationVersionRepository;
    @Mock private ConfigurationRepository configurationRepository;
    @Mock private ConfigurationApplicationRepository configurationApplicationRepository;
    @Mock private DeviceRepository deviceRepository;
    @Mock private MqttPublisher mqttPublisher;

    @InjectMocks private AppBundleService service;

    private static Application app(String id, String pkg) {
        Application a = new Application();
        a.setId(id);
        a.setPkg(pkg);
        a.setName(pkg);
        return a;
    }

    private static Configuration config(String id, String name) {
        Configuration c = new Configuration();
        c.setId(id);
        c.setName(name);
        return c;
    }

    private static AppBundleItem item(AppBundle bundle, Application app) {
        AppBundleItem it = new AppBundleItem();
        it.setBundle(bundle);
        it.setApplication(app);
        it.setRemove(false);
        it.setShowIcon(true);
        it.setHidden(false);
        it.setKeycode(0);
        it.setBottom(false);
        it.setLongtap(false);
        it.setSortOrder(0);
        return it;
    }

    private static ConfigurationApplication ca(Configuration c, Application a) {
        ConfigurationApplication ca = new ConfigurationApplication();
        ca.setConfiguration(c);
        ca.setApplication(a);
        ca.setRemove(false);
        ca.setShowIcon(true);
        ca.setHidden(false);
        ca.setKeycode(0);
        ca.setBottom(false);
        ca.setLongtap(false);
        ca.setSortOrder(0);
        return ca;
    }

    @Test
    @DisplayName("Создание с занятым именем отклоняется 409")
    void createRejectsDuplicateName() {
        when(bundleRepository.findByNameIgnoreCase(anyString()))
                .thenReturn(Optional.of(new AppBundle()));

        AppBundleRequest req = new AppBundleRequest();
        req.setName("Набор");
        req.setItems(List.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.create(req));
        assertEquals(409, ex.getStatusCode().value());
        verify(bundleRepository, never()).save(any());
    }

    @Test
    @DisplayName("Применение пустого пакета отклоняется 400")
    void applyRejectsEmptyBundle() {
        AppBundle bundle = new AppBundle();
        bundle.setId("b1");
        bundle.setName("Пустой");
        when(bundleRepository.findById("b1")).thenReturn(Optional.of(bundle));

        ApplyBundleRequest req = new ApplyBundleRequest();
        req.setConfigurationIds(List.of("c1"));
        req.setStrategy("ADD");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.apply("b1", req));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("ADD: элемент добавляется в конфигурацию, прочие приложения не трогаются")
    void applyAddKeepsOtherApplications() {
        Application a1 = app("app1", "com.a.one");
        AppBundle bundle = new AppBundle();
        bundle.setId("b1");
        bundle.setName("Набор");
        bundle.getItems().add(item(bundle, a1));
        when(bundleRepository.findById("b1")).thenReturn(Optional.of(bundle));

        Configuration c1 = config("c1", "Config 1");
        when(configurationRepository.findById("c1")).thenReturn(Optional.of(c1));

        Application other = app("app9", "com.other");
        List<ConfigurationApplication> rows = new ArrayList<>(List.of(ca(c1, other)));
        when(configurationApplicationRepository.findByConfigurationId("c1")).thenReturn(rows);

        ApplyBundleRequest req = new ApplyBundleRequest();
        req.setConfigurationIds(List.of("c1"));
        req.setStrategy("ADD");

        ApplyBundleResult result = service.apply("b1", req);

        assertEquals(1, result.getAdded());
        assertEquals(0, result.getRemoved());
        assertEquals(1, result.getConfigurations());
        verify(configurationApplicationRepository, never()).deleteAll(any());
    }

    @Test
    @DisplayName("REPLACE: текущий состав конфигурации удаляется и заменяется составом пакета")
    void applyReplaceReplacesWholeComposition() {
        Application a1 = app("app1", "com.a.one");
        AppBundle bundle = new AppBundle();
        bundle.setId("b1");
        bundle.setName("Набор");
        bundle.getItems().add(item(bundle, a1));
        when(bundleRepository.findById("b1")).thenReturn(Optional.of(bundle));

        Configuration c1 = config("c1", "Config 1");
        when(configurationRepository.findById("c1")).thenReturn(Optional.of(c1));

        Application other = app("app9", "com.other");
        List<ConfigurationApplication> rows = new ArrayList<>(List.of(ca(c1, other)));
        when(configurationApplicationRepository.findByConfigurationId("c1")).thenReturn(rows);

        ApplyBundleRequest req = new ApplyBundleRequest();
        req.setConfigurationIds(List.of("c1"));
        req.setStrategy("REPLACE");

        ApplyBundleResult result = service.apply("b1", req);

        assertEquals(1, result.getRemoved());
        assertEquals(1, result.getAdded());
        verify(configurationApplicationRepository).deleteAll(any());
    }

    @Test
    @DisplayName("Идентичный элемент пропускается (skipped), повторной записи нет")
    void applySkipsIdenticalItem() {
        Application a1 = app("app1", "com.a.one");
        AppBundle bundle = new AppBundle();
        bundle.setId("b1");
        bundle.setName("Набор");
        bundle.getItems().add(item(bundle, a1));
        when(bundleRepository.findById("b1")).thenReturn(Optional.of(bundle));

        Configuration c1 = config("c1", "Config 1");
        when(configurationRepository.findById("c1")).thenReturn(Optional.of(c1));

        List<ConfigurationApplication> rows = new ArrayList<>(List.of(ca(c1, a1)));
        when(configurationApplicationRepository.findByConfigurationId("c1")).thenReturn(rows);

        ApplyBundleRequest req = new ApplyBundleRequest();
        req.setConfigurationIds(List.of("c1"));
        req.setStrategy("ADD");

        ApplyBundleResult result = service.apply("b1", req);

        assertEquals(0, result.getAdded());
        assertEquals(1, result.getSkipped());
    }

    @Test
    @DisplayName("Создание с несуществующим приложением отклоняется 400")
    void createRejectsUnknownApplication() {
        when(bundleRepository.findByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(applicationRepository.findById("missing")).thenReturn(Optional.empty());

        AppBundleRequest req = new AppBundleRequest();
        req.setName("Набор");
        AppBundleItemRequest it = new AppBundleItemRequest();
        it.setApplicationId("missing");
        req.setItems(List.of(it));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.create(req));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Создание с пустым именем отклоняется 400")
    void createRejectsBlankName() {
        AppBundleRequest req = new AppBundleRequest();
        req.setName("   ");
        req.setItems(List.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.create(req));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Пакет не найден — 404")
    void getRejectsUnknownBundle() {
        when(bundleRepository.findById("nope")).thenReturn(Optional.empty());
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.get("nope"));
        assertEquals(404, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Правка пакета сбрасывает изменения (flush) ДО добавления состава — защита от дублей (дефект 2026-12-27)")
    void updateFlushesBeforeAddingItems() {
        // Дефект: clear() + addAll() без flush давали duplicate key на ux_app_bundle_items_app
        // (bundle_id, application_id): INSERT новых строк уходил в БД раньше DELETE старых → 400.
        Application a1 = app("app1", "com.a.one");
        Application a2 = app("app2", "com.a.two");

        AppBundle bundle = new AppBundle();
        bundle.setId("b1");
        bundle.setName("Старое имя");
        bundle.getItems().add(item(bundle, a1));
        when(bundleRepository.findById("b1")).thenReturn(Optional.of(bundle));
        when(bundleRepository.findByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(applicationRepository.findById("app2")).thenReturn(Optional.of(a2));
        // save() возвращает тот же объект (репозиторий не меняет сущность при update).
        when(bundleRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AppBundleRequest req = new AppBundleRequest();
        req.setName("Новое имя");
        AppBundleItemRequest it = new AppBundleItemRequest();
        it.setApplicationId("app2");
        req.setItems(List.of(it));

        service.update("b1", req);

        // Состав заменён полностью, а flush выполнен ДО добавления новых элементов.
        assertEquals(1, bundle.getItems().size());
        assertEquals("app2", bundle.getItems().get(0).getApplication().getId());
        var inOrder = org.mockito.Mockito.inOrder(bundleRepository);
        inOrder.verify(bundleRepository).flush();
        inOrder.verify(bundleRepository).save(bundle);
    }

    @Test
    @DisplayName("Правка с занятым именем другого пакета — 409")
    void updateRejectsDuplicateNameOfAnotherBundle() {
        AppBundle bundle = new AppBundle();
        bundle.setId("b1");
        bundle.setName("Моё имя");
        when(bundleRepository.findById("b1")).thenReturn(Optional.of(bundle));

        AppBundle other = new AppBundle();
        other.setId("b2");
        other.setName("Занятое имя");
        when(bundleRepository.findByNameIgnoreCase("Занятое имя")).thenReturn(Optional.of(other));

        AppBundleRequest req = new AppBundleRequest();
        req.setName("Занятое имя");
        req.setItems(List.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.update("b1", req));
        assertEquals(409, ex.getStatusCode().value());
        verify(bundleRepository, never()).flush();
    }
}
