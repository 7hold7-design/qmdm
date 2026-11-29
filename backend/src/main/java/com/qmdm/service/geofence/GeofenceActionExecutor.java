package com.qmdm.service.geofence;

import com.qmdm.dto.geofence.GeofenceAction;
import com.qmdm.dto.hmdm.PushMessage;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Command;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.model.Geofence;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.AuditService;
import com.qmdm.service.DeviceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Исполнение действий геозоны (G5).
 *
 * <p><b>Когда вызывается.</b> Из {@code GeofenceMonitorService} на подтверждённом переходе
 * границы (для зон с действиями — после N точек подряд, см. модель {@code GeofenceDeviceState}).
 * Само исполнение планируется <b>после коммита</b> транзакции оценки: иначе команда ушла бы,
 * а транзакция откатилась ({@code 04-security-mdm.md} §3: побочные эффекты без отката).
 *
 * <p><b>Безопасность</b> ({@code 04-security-mdm.md} §3.1, §3.2). Опасные действия
 * перепроверяются на момент исполнения ({@link GeofenceActionPolicy#canExecute}): флаг зоны
 * {@code allowDangerousActions} мог быть снят между сохранением и срабатыванием. Действие,
 * не прошедшее проверку, <b>не выполняется</b> и попадает в ответ как {@code skipped}.
 *
 * <p><b>Секреты не пишутся</b> в аудит и логи — только идентификаторы и типы.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeofenceActionExecutor {

    /** Результат одного действия — для сообщения оповещения и аудита. */
    public record Outcome(String actionType, String result, String detail) {
    }

    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;
    private final MqttPublisher mqttPublisher;
    private final AuditService auditService;
    private final DomainEventPublisher eventPublisher;
    /**
     * Доставка команд устройству. Именно здесь команда превращается в <b>правильный push-тип</b>
     * ({@code reboot}/{@code wipeData}/{@code passwordReset}/…), а не в общий {@code configUpdated}:
     * без этого действия «перезагрузить», «стереть» и др. не доходили до устройства, оставаясь
     * {@code PENDING} (дефект геозон).
     */
    private final DeviceService deviceService;

    /** TTL команды-действия: устройство может быть offline (панельные команды живут 5 минут). */
    static final int ACTION_COMMAND_TTL_MINUTES = 30;

    /**
     * Запланированное действие: записи <b>уже сделаны</b> в транзакции вызывающего,
     * осталось выполнить побочный эффект — публикацию push (после коммита) и аудит.
     *
     * @param action      исходное действие (нужно для человекочитаемого описания в аудите)
     * @param outcome     результат на момент планирования ({@code pending}/{@code skipped}/…)
     * @param commandType тип команды устройства — для метрики и логов при публикации
     * @param commandId   {@code commands.id}; {@code null} — действие без команды
     * @param push        push-сообщение к отправке; {@code null} — отправлять нечего
     */
    public record Planned(GeofenceAction action, Outcome outcome, Command.CommandType commandType,
                          String commandId, com.qmdm.dto.hmdm.PushMessage push) {
    }

    /**
     * Планирует и применяет действия зоны.
     *
     * <p><b>Две фазы — принципиально.</b>
     * <ol>
     *   <li><b>Планирование (в текущей транзакции).</b> Здесь создаются все записи: строки
     *       {@code commands}, флаг {@code devices.locked}/{@code lock_message}, назначение
     *       конфигурации. Они коммитятся вместе со срабатыванием зоны: если приём координат
     *       откатится — не останется ни команды, ни флага, ни push.</li>
     *   <li><b>Доставка (после коммита).</b> Только побочные эффекты: публикация push и запись
     *       аудита. Аудит идёт в собственной транзакции ({@code AuditService}, REQUIRES_NEW).</li>
     * </ol>
     *
     * <p><b>Почему не «всё после коммита».** Ранее записи выполнялись в
     * {@code TransactionSynchronization.afterCommit}, где ресурс транзакции ещё привязан к потоку:
     * вложенный {@code @Transactional(REQUIRED)} присоединялся к уже закоммиченной транзакции и
     * молча не коммитился. В журнале действие значилось {@code applied}, а на устройстве ничего
     * не происходило (реальный дефект: {@code devices.locked} оставался {@code false}, строки
     * команды в БД не было, телефон не блокировался).
     *
     * @param zone     зона, границу которой пересёк устройство
     * @param deviceId {@code devices.device_id}
     * @param trigger  {@code ENTER} | {@code EXIT}
     * @return итоги действий, если их удалось выполнить синхронно (вне транзакции);
     *         пусто, если доставка отложена до коммита — результат появится в аудите
     */
    public List<Outcome> planActions(Geofence zone, String deviceId, String trigger) {
        List<GeofenceAction> actions = GeofenceActionPolicy.applicable(zone.getActions(), trigger);
        if (actions.isEmpty()) return List.of();

        List<Planned> planned;
        try {
            planned = plan(zone, deviceId, actions);
        } catch (Exception ex) {
            // Действие — вторично: приём координат не должен страдать из-за сбоя планирования.
            log.warn("Geofence action planning failed for zone={} device={}: {}",
                    zone.getId(), deviceId, ex.getMessage());
            return List.of();
        }
        if (planned.isEmpty()) return List.of();

        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        deliver(zone, deviceId, trigger, planned);
                    } catch (Exception ex) {
                        log.warn("Geofence action delivery failed for zone={} device={}: {}",
                                zone.getId(), deviceId, ex.getMessage());
                    }
                }
            });
            return List.of();
        }
        return deliver(zone, deviceId, trigger, planned);
    }

    /** Фаза 1: проверка политики и <b>записи</b> — в транзакции вызывающего. */
    private List<Planned> plan(Geofence zone, String deviceId, List<GeofenceAction> actions) {
        Device device = deviceRepository.findByDeviceId(deviceId).orElse(null);
        if (device == null) {
            log.warn("Geofence action skipped: device {} not found", deviceId);
            return List.of();
        }

        boolean allowDangerous = zone.getAllowDangerousActions() != null && zone.getAllowDangerousActions();
        List<Planned> planned = new ArrayList<>();
        for (GeofenceAction action : actions) {
            planned.add(planOne(device, action, allowDangerous));
        }
        return planned;
    }

    /** Планирует одно действие с повторной проверкой политики и логикой по типу. */
    private Planned planOne(Device device, GeofenceAction action, boolean allowDangerous) {
        String type = upper(action.getActionType());

        // Повторная проверка на момент исполнения: флаг зоны мог измениться.
        boolean targetHasNewServerUrl = GeofenceAction.TYPE_ASSIGN_CONFIGURATION.equals(type)
                && hasNewServerUrl(action.getConfigurationId());
        if (!GeofenceActionPolicy.canExecute(action, targetHasNewServerUrl, allowDangerous)) {
            return new Planned(action,
                    new Outcome(type, "skipped", "Опасное действие запрещено политикой зоны"),
                    null, null, null);
        }

        try {
            return switch (type) {
                case GeofenceAction.TYPE_ASSIGN_CONFIGURATION -> planAssign(device, action);
                case GeofenceAction.TYPE_SEND_COMMAND, GeofenceAction.TYPE_LOCK_SCREEN,
                     GeofenceAction.TYPE_UNLOCK_SCREEN, GeofenceAction.TYPE_ENABLE_KIOSK,
                     GeofenceAction.TYPE_DISABLE_KIOSK -> planCommand(device, action, type);
                case GeofenceAction.TYPE_SEND_PUSH -> planPush(action);
                default -> new Planned(action,
                        new Outcome(type, "skipped", "Неизвестный тип действия"), null, null, null);
            };
        } catch (Exception ex) {
            log.warn("Geofence action {} planning for device {} failed: {}",
                    type, device.getDeviceId(), ex.getMessage());
            return new Planned(action, new Outcome(type, "failed", ex.getMessage()), null, null, null);
        }
    }

    /** {@code ASSIGN_CONFIGURATION}: серверное назначение + push {@code configUpdated}. */
    private Planned planAssign(Device device, GeofenceAction action) {
        String configId = action.getConfigurationId();
        if (configId == null || !configurationRepository.existsById(configId)) {
            return new Planned(action,
                    new Outcome(GeofenceAction.TYPE_ASSIGN_CONFIGURATION, "failed", "Конфигурация не найдена"),
                    null, null, null);
        }
        if (configId.equals(device.getConfigurationId())) {
            // Идемпотентность: конфигурация уже целевая — ничего не делаем (иначе «повтор на
            // каждом срабатывании» и лишние перезагрузки конфигурации на устройстве).
            return new Planned(action,
                    new Outcome(GeofenceAction.TYPE_ASSIGN_CONFIGURATION, "noop", "Конфигурация уже назначена"),
                    null, null, null);
        }
        // Назначение — это запись, поэтому выполняется в транзакции вызывающего (фаза 1).
        // Раньше оно выполнялось после коммита и молча терялось.
        device.setConfigurationId(configId);
        deviceRepository.save(device);
        eventPublisher.deviceUpdated(device.getDeviceId());

        return new Planned(action,
                new Outcome(GeofenceAction.TYPE_ASSIGN_CONFIGURATION, "pending", "configurationId=" + configId),
                null, null, configUpdatedPush());
    }

    /**
     * Фаза 2: доставка <b>после коммита</b> — публикация push и запись аудита.
     *
     * <p>Записей в БД здесь нет намеренно (см. {@link #planActions}): отметку «отправлена»
     * делает {@code DeviceService} в собственной транзакции
     * ({@code publishPreparedCommand}), аудит — {@code AuditService} (REQUIRES_NEW).
     */
    private List<Outcome> deliver(Geofence zone, String deviceId, String trigger, List<Planned> planned) {
        List<Outcome> outcomes = new ArrayList<>(planned.size());
        for (Planned item : planned) {
            Outcome outcome = item.outcome();
            boolean publishable = item.push() != null
                    && !"failed".equals(outcome.result()) && !"skipped".equals(outcome.result());
            if (publishable) {
                boolean published = publish(deviceId, item);
                outcome = new Outcome(outcome.actionType(), published ? "applied" : "pending",
                        outcome.detail());
            }
            outcomes.add(outcome);
            auditService.record(AuditService.ACTION_GEOFENCE_ACTION, AuditService.ENTITY_GEOFENCE,
                    zone.getId(), actionDetails(deviceId, trigger, item.action(), outcome));
        }
        if (!outcomes.isEmpty()) {
            log.info("Geofence actions for zone={} device={} trigger={}: {}",
                    zone.getId(), deviceId, trigger, outcomes.size());
        }
        return outcomes;
    }

    /**
     * Публикует push одного действия.
     *
     * <p>Для команд это делает {@code DeviceService} — он же переводит запись в {@code SENT}
     * и считает метрику. Для действий без команды ({@code SEND_PUSH},
     * {@code ASSIGN_CONFIGURATION}) публикация идёт напрямую в брокер.
     */
    private boolean publish(String deviceId, Planned item) {
        if (item.commandId() == null) {
            return mqttPublisher.publishPushMessage(deviceId, item.push());
        }
        DeviceService.PreparedCommand prepared =
                new DeviceService.PreparedCommand(item.commandId(), item.push());
        return deviceService.publishPreparedCommand(deviceId, item.commandType(), prepared)
                == DeviceService.Delivery.PUBLISHED;
    }

    /** {@code SEND_COMMAND} и его псевдонимы (lock/unlock/kiosk) — через {@code DeviceService}. */
    private Planned planCommand(Device device, GeofenceAction action, String type) {
        Command.CommandType commandType = resolveCommandType(action, type);
        if (commandType == null) {
            return new Planned(action, new Outcome(type, "failed", "Неизвестная команда"), null, null, null);
        }
        Map<String, Object> params = new LinkedHashMap<>();
        if (commandType == Command.CommandType.LOCK_DEVICE && action.getLockMessage() != null) {
            // Ключ `lockMessage` — тот же, что читает общий путь доставки
            // (`DeviceService.extractLockMessage` → `devices.lock_message`).
            params.put("lockMessage", action.getLockMessage());
        }
        if (action.getParameters() != null) {
            params.putAll(action.getParameters());
        }

        // Запись делается ЗДЕСЬ — в транзакции вызывающего, вместе со срабатыванием зоны:
        // команда и флаги устройства коммитятся атомарно с переходом границы. Раньше запись
        // выполнялась после коммита и молча терялась (см. planActions).
        // Общий путь DeviceService превращает команду в правильный push-тип
        // (reboot/wipeData/enableKiosk/…), а не в общий configUpdated.
        DeviceService.PreparedCommand prepared = deviceService.prepareCommandToDevice(
                device.getDeviceId(), commandType, params.isEmpty() ? null : params,
                ACTION_COMMAND_TTL_MINUTES);
        if (prepared == null) {
            return new Planned(action, new Outcome(type, "failed", "Команда не подготовлена"),
                    null, null, null);
        }

        // Итог (applied/pending) определится при доставке: публикация идёт после коммита.
        Outcome outcome = prepared.pushSupported()
                ? new Outcome(type, "pending", "command=" + commandType.name())
                : new Outcome(type, "failed",
                        "Команда не поддерживается устройством: " + commandType.name());
        return new Planned(action, outcome, commandType, prepared.id(), prepared.push());
    }

    /** {@code SEND_PUSH}: прямое push-сообщение заданного типа (payload не несём — секретов нет). */
    private Planned planPush(GeofenceAction action) {
        String messageType = action.getMessageType();
        if (messageType == null || messageType.isBlank()) {
            return new Planned(action,
                    new Outcome(GeofenceAction.TYPE_SEND_PUSH, "failed", "messageType не задан"),
                    null, null, null);
        }
        PushMessage push = new PushMessage();
        push.setMessageType(messageType);
        push.setPayload(null);
        return new Planned(action,
                new Outcome(GeofenceAction.TYPE_SEND_PUSH, "pending", "messageType=" + messageType),
                null, null, push);
    }

    /** Псевдонимы действия → тип команды устройства. */
    private static Command.CommandType resolveCommandType(GeofenceAction action, String type) {
        return switch (type) {
            case GeofenceAction.TYPE_LOCK_SCREEN -> Command.CommandType.LOCK_DEVICE;
            case GeofenceAction.TYPE_UNLOCK_SCREEN -> Command.CommandType.UNLOCK_DEVICE;
            case GeofenceAction.TYPE_ENABLE_KIOSK -> Command.CommandType.ENABLE_KIOSK_MODE;
            case GeofenceAction.TYPE_DISABLE_KIOSK -> Command.CommandType.DISABLE_KIOSK_MODE;
            default -> GeofenceActionPolicy.parseCommandType(action.getCommandType());
        };
    }

    /** Push «перечитай конфигурацию» — используется назначением конфигурации (фаза 2). */
    private PushMessage configUpdatedPush() {
        PushMessage push = new PushMessage();
        push.setMessageType("configUpdated");
        push.setPayload(null);
        return push;
    }

    private boolean hasNewServerUrl(String configId) {
        if (configId == null) return false;
        return configurationRepository.findById(configId)
                .map(Configuration::getNewServerUrl)
                .filter(v -> v != null && !v.isBlank())
                .isPresent();
    }

    /** Детали аудита — без секретов, с человекочитаемым описанием действия. */
    private Map<String, Object> actionDetails(String deviceId, String trigger,
                                              GeofenceAction action, Outcome outcome) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("deviceId", deviceId);
        d.put("trigger", trigger);
        d.put("actionType", outcome.actionType());
        d.put("result", outcome.result());
        d.put("description", GeofenceActionPolicy.describe(action));
        if (outcome.detail() != null) d.put("detail", outcome.detail());
        return d;
    }

    private static String upper(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase();
    }
}
