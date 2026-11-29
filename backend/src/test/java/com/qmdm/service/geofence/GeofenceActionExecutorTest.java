package com.qmdm.service.geofence;

import com.qmdm.dto.geofence.GeofenceAction;
import com.qmdm.dto.hmdm.PushMessage;
import com.qmdm.model.Command;
import com.qmdm.model.Device;
import com.qmdm.model.Geofence;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.AuditService;
import com.qmdm.service.DeviceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты исполнителя действий геозоны ({@link GeofenceActionExecutor}).
 *
 * <p><b>Главный инвариант — «записи до коммита, доставка после».</b> Ранее исполнитель писал
 * в БД внутри {@code TransactionSynchronization.afterCommit}, где вложенный
 * {@code @Transactional(REQUIRED)} присоединялся к <i>уже закоммиченной</i> транзакции и молча
 * не коммитился: в аудите стояло {@code applied}, а строки {@code commands} и флага
 * {@code devices.locked} в БД не появлялось — телефон не блокировался (реальный дефект,
 * найденный на прод-контуре). Поэтому тесты фиксируют разделение фаз: в планировании запись
 * создаётся ({@code prepareCommandToDevice}), в доставке — только публикация через
 * {@code DeviceService} и аудит.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GeofenceActionExecutorTest {

    @Mock private DeviceRepository deviceRepository;
    @Mock private ConfigurationRepository configurationRepository;
    @Mock private com.qmdm.mqtt.MqttPublisher mqttPublisher;
    @Mock private AuditService auditService;
    @Mock private com.qmdm.event.DomainEventPublisher eventPublisher;
    @Mock private DeviceService deviceService;

    private GeofenceActionExecutor executor;

    @BeforeEach
    void setUp() {
        executor = new GeofenceActionExecutor(deviceRepository, configurationRepository,
                mqttPublisher, auditService, eventPublisher, deviceService);
    }

    private Device device() {
        Device d = new Device();
        d.setDeviceId("dev-1");
        return d;
    }

    private Geofence zone(GeofenceAction... actions) {
        Geofence g = new Geofence();
        g.setId("zone-1");
        g.setName("NITec");
        g.setEnabled(true);
        g.setActions(List.of(actions));
        g.setAllowDangerousActions(true);
        return g;
    }

    private GeofenceAction action(String trigger, String actionType) {
        GeofenceAction a = new GeofenceAction();
        a.setTrigger(trigger);
        a.setActionType(actionType);
        a.setEnabled(true);
        return a;
    }

    private GeofenceAction sendCommand(String commandType) {
        GeofenceAction a = action(GeofenceAction.TRIGGER_ENTER, GeofenceAction.TYPE_SEND_COMMAND);
        a.setCommandType(commandType);
        return a;
    }

    private PushMessage push(String messageType) {
        PushMessage p = new PushMessage();
        p.setMessageType(messageType);
        return p;
    }

    private void deviceExists() {
        when(deviceRepository.findByDeviceId("dev-1")).thenReturn(Optional.of(device()));
    }

    @Test
    @DisplayName("LOCK_SCREEN: запись создаётся в планировании, публикация идёт через DeviceService")
    void lockScreenPlansCommandAndPublishesIt() {
        deviceExists();
        when(deviceService.prepareCommandToDevice(eq("dev-1"), eq(Command.CommandType.LOCK_DEVICE), any(), eq(30)))
                .thenReturn(new DeviceService.PreparedCommand("cmd-1", push("configUpdated")));
        when(deviceService.publishPreparedCommand(eq("dev-1"), eq(Command.CommandType.LOCK_DEVICE), any()))
                .thenReturn(DeviceService.Delivery.PUBLISHED);

        GeofenceAction a = action(GeofenceAction.TRIGGER_EXIT, GeofenceAction.TYPE_LOCK_SCREEN);
        a.setLockMessage("Покинул объект");

        List<GeofenceActionExecutor.Outcome> outcomes = executor.planActions(zone(a), "dev-1", "EXIT");

        assertEquals(1, outcomes.size());
        assertEquals("applied", outcomes.get(0).result());

        // Запись — с причиной блокировки: её читает DeviceService.extractLockMessage
        // и кладёт в devices.lock_message (источник текста на экране блокировки).
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
        verify(deviceService).prepareCommandToDevice(eq("dev-1"),
                eq(Command.CommandType.LOCK_DEVICE), params.capture(), eq(30));
        assertEquals("Покинул объект", params.getValue().get("lockMessage"));

        // Публикуется ровно та запись, что создана в планировании (id + push).
        ArgumentCaptor<DeviceService.PreparedCommand> prepared =
                ArgumentCaptor.forClass(DeviceService.PreparedCommand.class);
        verify(deviceService).publishPreparedCommand(eq("dev-1"),
                eq(Command.CommandType.LOCK_DEVICE), prepared.capture());
        assertEquals("cmd-1", prepared.getValue().id());
        assertEquals("configUpdated", prepared.getValue().push().getMessageType());
    }

    @Test
    @DisplayName("SEND_COMMAND{REBOOT}: команда идёт как REBOOT, а не общим configUpdated")
    void rebootActionUsesRealCommandType() {
        deviceExists();
        when(deviceService.prepareCommandToDevice(eq("dev-1"), any(), any(), anyInt()))
                .thenReturn(new DeviceService.PreparedCommand("cmd-2", push("reboot")));
        when(deviceService.publishPreparedCommand(anyString(), any(), any()))
                .thenReturn(DeviceService.Delivery.PUBLISHED);

        executor.planActions(zone(sendCommand("REBOOT")), "dev-1", "ENTER");

        ArgumentCaptor<Command.CommandType> type = ArgumentCaptor.forClass(Command.CommandType.class);
        verify(deviceService).prepareCommandToDevice(eq("dev-1"), type.capture(), any(), eq(30));
        assertEquals(Command.CommandType.REBOOT, type.getValue(),
                "действие обязано исполняться реальным типом команды, а не configUpdated");
    }

    @Test
    @DisplayName("ENABLE_KIOSK идёт типом ENABLE_KIOSK_MODE (у клиента теперь есть push-маппинг)")
    void enableKioskUsesKioskCommandType() {
        deviceExists();
        when(deviceService.prepareCommandToDevice(eq("dev-1"), any(), any(), anyInt()))
                .thenReturn(new DeviceService.PreparedCommand("cmd-3", push("enableKiosk")));
        when(deviceService.publishPreparedCommand(anyString(), any(), any()))
                .thenReturn(DeviceService.Delivery.PUBLISHED);

        GeofenceAction a = action(GeofenceAction.TRIGGER_ENTER, GeofenceAction.TYPE_ENABLE_KIOSK);

        List<GeofenceActionExecutor.Outcome> outcomes = executor.planActions(zone(a), "dev-1", "ENTER");

        verify(deviceService).prepareCommandToDevice(eq("dev-1"),
                eq(Command.CommandType.ENABLE_KIOSK_MODE), any(), eq(30));
        assertEquals("applied", outcomes.get(0).result());
    }

    @Test
    @DisplayName("DISABLE_KIOSK идёт типом DISABLE_KIOSK_MODE")
    void disableKioskUsesKioskCommandType() {
        deviceExists();
        when(deviceService.prepareCommandToDevice(eq("dev-1"), any(), any(), anyInt()))
                .thenReturn(new DeviceService.PreparedCommand("cmd-4", push("disableKiosk")));
        when(deviceService.publishPreparedCommand(anyString(), any(), any()))
                .thenReturn(DeviceService.Delivery.PUBLISHED);

        GeofenceAction a = action(GeofenceAction.TRIGGER_EXIT, GeofenceAction.TYPE_DISABLE_KIOSK);

        executor.planActions(zone(a), "dev-1", "EXIT");

        verify(deviceService).prepareCommandToDevice(eq("dev-1"),
                eq(Command.CommandType.DISABLE_KIOSK_MODE), any(), eq(30));
    }

    @Test
    @DisplayName("Фаза доставки повторно не пишет: prepare вызывается ровно один раз")
    void deliveryPhaseDoesNotRepeatWrites() {
        deviceExists();
        when(deviceService.prepareCommandToDevice(eq("dev-1"), any(), any(), anyInt()))
                .thenReturn(new DeviceService.PreparedCommand("cmd-5", push("reboot")));
        when(deviceService.publishPreparedCommand(anyString(), any(), any()))
                .thenReturn(DeviceService.Delivery.PUBLISHED);

        executor.planActions(zone(sendCommand("REBOOT")), "dev-1", "ENTER");

        verify(deviceService, times(1)).prepareCommandToDevice(eq("dev-1"), any(), any(), anyInt());
        verify(deviceRepository, never()).save(any());
    }

    @Test
    @DisplayName("Команда без push-маппинга → failed, публикации нет")
    void unsupportedCommandReportedAsFailed() {
        deviceExists();
        when(deviceService.prepareCommandToDevice(eq("dev-1"), any(), any(), anyInt()))
                .thenReturn(new DeviceService.PreparedCommand("cmd-6", null));

        List<GeofenceActionExecutor.Outcome> outcomes =
                executor.planActions(zone(sendCommand("CLEAR_APP_DATA")), "dev-1", "ENTER");

        assertEquals("failed", outcomes.get(0).result());
        verify(deviceService, never()).publishPreparedCommand(anyString(), any(), any());
        verify(mqttPublisher, never()).publishPushMessage(anyString(), any());
    }

    @Test
    @DisplayName("MQTT недоступен → pending (устройство заберёт polling-ом), а не applied")
    void publishFailureLeavesCommandPending() {
        deviceExists();
        when(deviceService.prepareCommandToDevice(eq("dev-1"), any(), any(), anyInt()))
                .thenReturn(new DeviceService.PreparedCommand("cmd-7", push("configUpdated")));
        when(deviceService.publishPreparedCommand(anyString(), any(), any()))
                .thenReturn(DeviceService.Delivery.QUEUED_FOR_POLLING);

        List<GeofenceActionExecutor.Outcome> outcomes =
                executor.planActions(zone(sendCommand("LOCK_DEVICE")), "dev-1", "ENTER");

        assertEquals("pending", outcomes.get(0).result());
    }

    @Test
    @DisplayName("Опасное действие без флага зоны → skipped, ни записи, ни публикации")
    void dangerousActionSkippedWithoutZoneFlag() {
        deviceExists();
        Geofence zone = zone(sendCommand("WIPE_DEVICE"));
        zone.setAllowDangerousActions(false);

        List<GeofenceActionExecutor.Outcome> outcomes = executor.planActions(zone, "dev-1", "ENTER");

        assertEquals("skipped", outcomes.get(0).result());
        verify(deviceService, never()).prepareCommandToDevice(anyString(), any(), any(), anyInt());
        verify(deviceService, never()).publishPreparedCommand(anyString(), any(), any());
    }

    @Test
    @DisplayName("ASSIGN_CONFIGURATION: назначение сохраняется (а не теряется после коммита)")
    void assignConfigurationIsPersisted() {
        Device d = device();
        d.setConfigurationId("cfg-old");
        when(deviceRepository.findByDeviceId("dev-1")).thenReturn(Optional.of(d));
        when(configurationRepository.existsById("cfg-new")).thenReturn(true);
        when(mqttPublisher.publishPushMessage(eq("dev-1"), any())).thenReturn(true);

        GeofenceAction a = action(GeofenceAction.TRIGGER_ENTER, GeofenceAction.TYPE_ASSIGN_CONFIGURATION);
        a.setConfigurationId("cfg-new");

        List<GeofenceActionExecutor.Outcome> outcomes = executor.planActions(zone(a), "dev-1", "ENTER");

        assertEquals("cfg-new", d.getConfigurationId());
        verify(deviceRepository).save(d);
        verify(eventPublisher).deviceUpdated("dev-1");
        assertEquals("applied", outcomes.get(0).result());
    }

    @Test
    @DisplayName("SEND_PUSH публикуется напрямую в брокер, команда не создаётся")
    void sendPushGoesStraightToBroker() {
        deviceExists();
        when(mqttPublisher.publishPushMessage(eq("dev-1"), any())).thenReturn(true);

        GeofenceAction a = action(GeofenceAction.TRIGGER_ENTER, GeofenceAction.TYPE_SEND_PUSH);
        a.setMessageType("runApp");

        List<GeofenceActionExecutor.Outcome> outcomes = executor.planActions(zone(a), "dev-1", "ENTER");

        ArgumentCaptor<PushMessage> published = ArgumentCaptor.forClass(PushMessage.class);
        verify(mqttPublisher).publishPushMessage(eq("dev-1"), published.capture());
        assertEquals("runApp", published.getValue().getMessageType());
        assertEquals("applied", outcomes.get(0).result());
        verify(deviceService, never()).prepareCommandToDevice(anyString(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("В аудит попадает фактическая судьба действия")
    void auditKeepsActualOutcome() {
        deviceExists();
        when(deviceService.prepareCommandToDevice(eq("dev-1"), any(), any(), anyInt()))
                .thenReturn(new DeviceService.PreparedCommand("cmd-8", push("reboot")));
        when(deviceService.publishPreparedCommand(anyString(), any(), any()))
                .thenReturn(DeviceService.Delivery.QUEUED_FOR_POLLING);

        executor.planActions(zone(sendCommand("REBOOT")), "dev-1", "ENTER");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(auditService).record(eq(AuditService.ACTION_GEOFENCE_ACTION),
                eq(AuditService.ENTITY_GEOFENCE), eq("zone-1"), details.capture());
        assertEquals("pending", details.getValue().get("result"));
        assertEquals("dev-1", details.getValue().get("deviceId"));
    }

    @Test
    @DisplayName("Устройство не найдено → действия не исполняются")
    void unknownDeviceDoesNothing() {
        when(deviceRepository.findByDeviceId("ghost")).thenReturn(Optional.empty());

        assertTrue(executor.planActions(zone(sendCommand("REBOOT")), "ghost", "ENTER").isEmpty());
        verify(deviceService, never()).prepareCommandToDevice(anyString(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("Действия другого триггера не исполняются")
    void actionsOfOtherTriggerAreIgnored() {
        deviceExists();
        GeofenceAction exitOnly = sendCommand("REBOOT");
        exitOnly.setTrigger(GeofenceAction.TRIGGER_EXIT);

        assertTrue(executor.planActions(zone(exitOnly), "dev-1", "ENTER").isEmpty());
        verify(deviceService, never()).prepareCommandToDevice(anyString(), any(), any(), anyInt());
    }
}
