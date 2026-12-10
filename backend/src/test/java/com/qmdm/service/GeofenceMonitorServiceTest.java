package com.qmdm.service;

import com.qmdm.model.Alert;
import com.qmdm.model.Device;
import com.qmdm.model.Geofence;
import com.qmdm.model.GeofenceDeviceState;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.GeofenceDeviceStateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты оценки геозон при поступлении координат (B2).
 *
 * <p><b>Главное, что здесь проверяется — оповещение только на ПЕРЕХОД.</b> Если бы
 * оповещение создавалось на каждое измерение внутри зоны, канал превратился бы в шум,
 * и реальный выход устройства из зоны потерялся бы среди одинаковых сообщений.
 * Отдельно зафиксировано поведение <b>первого замера</b>: он запоминает положение,
 * но оповещения не создаёт (иначе включение зоны завалило бы администратора письмами).
 */
@ExtendWith(MockitoExtension.class)
class GeofenceMonitorServiceTest {

    @Mock private DeviceRepository deviceRepository;
    @Mock private com.qmdm.repository.DeviceLocationRepository locationRepository;
    @Mock private GeofenceService geofenceService;
    @Mock private GeofenceDeviceStateRepository stateRepository;
    @Mock private AlertService alertService;
    @Mock private AlertSettingsService alertSettingsService;
    @Mock private com.qmdm.service.geofence.GeofenceActionExecutor actionExecutor;

    private GeofenceMonitorService service;

    private static final double ZONE_LAT = 43.238949;
    private static final double ZONE_LON = 76.889709;

    @BeforeEach
    void setUp() {
        service = new GeofenceMonitorService(deviceRepository, locationRepository, geofenceService,
                stateRepository, alertService, alertSettingsService, actionExecutor);
        lenient().when(alertSettingsService.isGeofenceEnabled()).thenReturn(true);
        lenient().when(stateRepository.save(any(GeofenceDeviceState.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private Device device() {
        Device d = new Device();
        d.setDeviceId("dev-1");
        d.setName("Планшет 1");
        return d;
    }

    private Geofence zone(int radiusM) {
        Geofence g = new Geofence();
        g.setId("zone-1");
        g.setName("Склад");
        g.setKind(Geofence.KIND_CIRCLE);
        g.setCenterLat(ZONE_LAT);
        g.setCenterLon(ZONE_LON);
        g.setRadiusM(radiusM);
        g.setEnabled(true);
        return g;
    }

    private void givenDeviceAndZone(Device d, Geofence z) {
        when(deviceRepository.findByDeviceId(d.getDeviceId())).thenReturn(Optional.of(d));
        when(geofenceService.findApplicable(d)).thenReturn(List.of(z));
    }

    private GeofenceDeviceState state(String zoneId, String deviceId, boolean inside) {
        GeofenceDeviceState s = new GeofenceDeviceState();
        s.setGeofenceId(zoneId);
        s.setDeviceId(deviceId);
        s.setInside(inside);
        return s;
    }

    @Test
    @DisplayName("Первый замер: положение запоминается, оповещение НЕ создаётся")
    void firstMeasurementStoresStateWithoutAlert() {
        Device d = device();
        Geofence z = zone(500);
        givenDeviceAndZone(d, z);
        when(stateRepository.findByGeofenceIdAndDeviceId(z.getId(), d.getDeviceId()))
                .thenReturn(Optional.empty());

        int created = service.evaluateDevice(d.getDeviceId(), ZONE_LAT, ZONE_LON, 1000L);

        assertEquals(0, created, "первое измерение не должно порождать оповещение");
        verify(alertService, never()).create(any(Alert.class));

        ArgumentCaptor<GeofenceDeviceState> captor = ArgumentCaptor.forClass(GeofenceDeviceState.class);
        verify(stateRepository).save(captor.capture());
        assertTrue(Boolean.TRUE.equals(captor.getValue().getInside()), "точка в центре — состояние «внутри»");
    }

    @Test
    @DisplayName("Выход из зоны: снаружи после «внутри» → оповещение GEOFENCE_EXIT")
    void exitCreatesAlert() {
        Device d = device();
        Geofence z = zone(500);
        givenDeviceAndZone(d, z);
        when(stateRepository.findByGeofenceIdAndDeviceId(z.getId(), d.getDeviceId()))
                .thenReturn(Optional.of(state(z.getId(), d.getDeviceId(), true)));

        double farLat = ZONE_LAT + 0.02; // ≈ 2.2 км — за пределами 500 м
        // Дебаунс: переход фиксируется двумя подряд точками на новой стороне.
        service.evaluateDevice(d.getDeviceId(), farLat, ZONE_LON, 2000L);
        int created = service.evaluateDevice(d.getDeviceId(), farLat, ZONE_LON, 2001L);

        assertEquals(1, created);
        ArgumentCaptor<Alert> captor = ArgumentCaptor.forClass(Alert.class);
        verify(alertService).create(captor.capture());
        Alert alert = captor.getValue();
        assertEquals(Alert.TYPE_GEOFENCE_EXIT, alert.getType());
        assertEquals(Alert.SEVERITY_WARNING, alert.getSeverity(), "выход из зоны важнее входа");
        assertEquals("dev-1", alert.getDeviceId());
        assertEquals("Склад", alert.getGeofenceName());
    }

    @Test
    @DisplayName("Вход в зону: внутри после «снаружи» → оповещение GEOFENCE_ENTER")
    void enterCreatesAlert() {
        Device d = device();
        Geofence z = zone(500);
        givenDeviceAndZone(d, z);
        when(stateRepository.findByGeofenceIdAndDeviceId(z.getId(), d.getDeviceId()))
                .thenReturn(Optional.of(state(z.getId(), d.getDeviceId(), false)));

        service.evaluateDevice(d.getDeviceId(), ZONE_LAT, ZONE_LON, 3000L);
        int created = service.evaluateDevice(d.getDeviceId(), ZONE_LAT, ZONE_LON, 3001L);

        assertEquals(1, created);
        ArgumentCaptor<Alert> captor = ArgumentCaptor.forClass(Alert.class);
        verify(alertService).create(captor.capture());
        assertEquals(Alert.TYPE_GEOFENCE_ENTER, captor.getValue().getType());
        assertEquals(Alert.SEVERITY_INFO, captor.getValue().getSeverity());
    }

    @Test
    @DisplayName("Положение не изменилось (внутри → внутри) → оповещения нет")
    void unchangedInsideProducesNoAlert() {
        Device d = device();
        Geofence z = zone(500);
        givenDeviceAndZone(d, z);
        when(stateRepository.findByGeofenceIdAndDeviceId(z.getId(), d.getDeviceId()))
                .thenReturn(Optional.of(state(z.getId(), d.getDeviceId(), true)));

        int created = service.evaluateDevice(d.getDeviceId(), ZONE_LAT, ZONE_LON, 4000L);

        assertEquals(0, created, "повторное измерение внутри зоны — не событие");
        verify(alertService, never()).create(any(Alert.class));
    }

    @Test
    @DisplayName("Положение не изменилось (снаружи → снаружи) → оповещения нет")
    void unchangedOutsideProducesNoAlert() {
        Device d = device();
        Geofence z = zone(500);
        givenDeviceAndZone(d, z);
        when(stateRepository.findByGeofenceIdAndDeviceId(z.getId(), d.getDeviceId()))
                .thenReturn(Optional.of(state(z.getId(), d.getDeviceId(), false)));

        int created = service.evaluateDevice(d.getDeviceId(), ZONE_LAT + 0.02, ZONE_LON, 5000L);

        assertEquals(0, created);
        verify(alertService, never()).create(any(Alert.class));
    }

    @Test
    @DisplayName("Оценка выключена настройкой → ничего не происходит и состояние не пишется")
    void disabledBySettingsDoesNothing() {
        when(alertSettingsService.isGeofenceEnabled()).thenReturn(false);

        int created = service.evaluateDevice("dev-1", ZONE_LAT, ZONE_LON, 1000L);

        assertEquals(0, created);
        verify(deviceRepository, never()).findByDeviceId(anyString());
        verify(stateRepository, never()).save(any(GeofenceDeviceState.class));
    }

    @Test
    @DisplayName("Устройство не зарегистрировано → 0, без обращения к зонам")
    void unknownDeviceIsIgnored() {
        when(deviceRepository.findByDeviceId("ghost")).thenReturn(Optional.empty());

        assertEquals(0, service.evaluateDevice("ghost", ZONE_LAT, ZONE_LON, 1000L));
        verify(geofenceService, never()).findApplicable(any());
    }

    @Test
    @DisplayName("Зон нет → 0, состояние не пишется")
    void noZonesProducesNothing() {
        Device d = device();
        when(deviceRepository.findByDeviceId(d.getDeviceId())).thenReturn(Optional.of(d));
        when(geofenceService.findApplicable(d)).thenReturn(List.of());

        assertEquals(0, service.evaluateDevice(d.getDeviceId(), ZONE_LAT, ZONE_LON, 1000L));
        verify(stateRepository, never()).save(any(GeofenceDeviceState.class));
    }

    @Test
    @DisplayName("null-координаты → 0 (битая точка не оценивается)")
    void nullCoordinatesAreIgnored() {
        assertEquals(0, service.evaluateDevice("dev-1", null, ZONE_LON, 1000L));
        assertEquals(0, service.evaluateDevice("dev-1", ZONE_LAT, null, 1000L));
    }

    @Test
    @DisplayName("Две зоны: переход по каждой → два оповещения")
    void multipleZonesProduceMultipleAlerts() {
        Device d = device();
        Geofence inside = zone(500);
        Geofence wider = zone(1000);
        wider.setId("zone-2");
        wider.setName("Территория");
        when(deviceRepository.findByDeviceId(d.getDeviceId())).thenReturn(Optional.of(d));
        when(geofenceService.findApplicable(d)).thenReturn(List.of(inside, wider));

        // Обеими зонами устройство было «внутри», точка — далеко снаружи.
        when(stateRepository.findByGeofenceIdAndDeviceId("zone-1", d.getDeviceId()))
                .thenReturn(Optional.of(state("zone-1", d.getDeviceId(), true)));
        when(stateRepository.findByGeofenceIdAndDeviceId("zone-2", d.getDeviceId()))
                .thenReturn(Optional.of(state("zone-2", d.getDeviceId(), true)));

        service.evaluateDevice(d.getDeviceId(), ZONE_LAT + 0.03, ZONE_LON, 6000L);
        int created = service.evaluateDevice(d.getDeviceId(), ZONE_LAT + 0.03, ZONE_LON, 6001L);

        assertEquals(2, created);
        verify(alertService, times(2)).create(any(Alert.class));
    }

    @Test
    @DisplayName("Переход «снаружи → внутрь» обновляет состояние на «внутри» и пишет время точки")
    void stateIsUpdatedAfterTransition() {
        Device d = device();
        Geofence z = zone(500);
        givenDeviceAndZone(d, z);
        when(stateRepository.findByGeofenceIdAndDeviceId(z.getId(), d.getDeviceId()))
                .thenReturn(Optional.of(state(z.getId(), d.getDeviceId(), false)));

        service.evaluateDevice(d.getDeviceId(), ZONE_LAT, ZONE_LON, 7000L);
        service.evaluateDevice(d.getDeviceId(), ZONE_LAT, ZONE_LON, 7001L);

        ArgumentCaptor<GeofenceDeviceState> captor = ArgumentCaptor.forClass(GeofenceDeviceState.class);
        verify(stateRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        GeofenceDeviceState last = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertTrue(Boolean.TRUE.equals(last.getInside()));
        assertEquals(7001L, last.getLastTs());
    }

    @Test
    @DisplayName("Выключенная зона: ни оповещения, ни действий, состояние не пишется")
    void disabledZoneIsIgnoredEvenOnTransition() {
        Device d = device();
        Geofence z = zone(500);
        z.setEnabled(false);
        givenDeviceAndZone(d, z);

        // Точка далеко снаружи — для включённой зоны это был бы GEOFENCE_EXIT.
        int created = service.evaluateDevice(d.getDeviceId(), ZONE_LAT + 0.02, ZONE_LON, 2000L);

        assertEquals(0, created, "выключенная зона не должна срабатывать");
        verify(alertService, never()).create(any(Alert.class));
        verify(actionExecutor, never()).planActions(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("Страховочный джоб (evaluateAll) не оценивает выключенные зоны")
    void evaluateAllSkipsDisabledZones() {
        // Репозиторий отдаёт только включённые зоны (findByEnabledTrue) — маршрут джоба.
        when(geofenceService.findEnabledEntities()).thenReturn(List.of());

        int created = service.evaluateAll();

        assertEquals(0, created);
        // Выключенные зоны недоступны джобу вовсе — он не должен их даже запрашивать.
        verify(alertService, never()).create(any(Alert.class));
    }

    @Test
    @DisplayName("Дебаунс: одиночный выброс не даёт оповещения; переход — после 2 подряд точек")
    void transitionRequiresTwoConsecutivePoints() {
        Device d = device();
        Geofence z = zone(500);
        givenDeviceAndZone(d, z);
        when(stateRepository.findByGeofenceIdAndDeviceId(z.getId(), d.getDeviceId()))
                .thenReturn(Optional.of(state(z.getId(), d.getDeviceId(), true))); // были внутри

        double farLat = ZONE_LAT + 0.02; // снаружи
        // 1-я точка снаружи — кандидат, но не подтверждение (выброс) → без оповещения.
        assertEquals(0, service.evaluateDevice(d.getDeviceId(), farLat, ZONE_LON, 100L));
        // 2-я подряд снаружи → переход подтверждён → GEOFENCE_EXIT.
        assertEquals(1, service.evaluateDevice(d.getDeviceId(), farLat, ZONE_LON, 101L));
        verify(alertService).create(any(Alert.class));
    }

    @Test
    @DisplayName("Дебаунс: возврат на прежнюю сторону сбрасывает счётчик кандидата")
    void returningToCommittedSideResetsCandidate() {
        Device d = device();
        Geofence z = zone(500);
        givenDeviceAndZone(d, z);
        when(stateRepository.findByGeofenceIdAndDeviceId(z.getId(), d.getDeviceId()))
                .thenReturn(Optional.of(state(z.getId(), d.getDeviceId(), true))); // были внутри

        double farLat = ZONE_LAT + 0.02; // снаружи (кандидат)
        assertEquals(0, service.evaluateDevice(d.getDeviceId(), farLat, ZONE_LON, 100L));   // candidate=1
        assertEquals(0, service.evaluateDevice(d.getDeviceId(), ZONE_LAT, ZONE_LON, 101L)); // прежняя сторона → reset
        assertEquals(0, service.evaluateDevice(d.getDeviceId(), farLat, ZONE_LON, 102L));   // candidate=1 снова
        verify(alertService, never()).create(any(Alert.class));
    }
}
