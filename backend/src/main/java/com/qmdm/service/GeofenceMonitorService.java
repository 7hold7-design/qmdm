package com.qmdm.service;

import com.qmdm.dto.geofence.GeofenceAction;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceLocation;
import com.qmdm.model.Geofence;
import com.qmdm.model.GeofenceDeviceState;
import com.qmdm.repository.DeviceLocationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.GeofenceDeviceStateRepository;
import com.qmdm.service.geofence.GeofenceActionExecutor;
import com.qmdm.service.geofence.GeofenceActionPolicy;
import com.qmdm.service.geofence.GeofenceEvaluator;
import com.qmdm.service.geofence.GeofenceTransition;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Оценка геозон при поступлении координат (B2).
 *
 * <p><b>Что делает.</b> Для точки, принятой {@code LocationService}, проверяет
 * применимые к устройству зоны и <b>сравнивает новое положение с сохранённым</b>.
 * Оповещение создаётся только на переход границы (снаружи → внутрь, внутрь → наружу) —
 * иначе устройство, стоящее внутри зоны, генерировало бы поток одинаковых оповещений.
 *
 * <p><b>Первый замер</b> по зоне оповещения не создаёт: нет «предыдущего» состояния,
 * а считать первым событием появление внутри зоны значило бы заваливать администратора
 * ложными срабатываниями в момент включения зоны.
 *
 * <p><b>Секретов не пишет</b> ({@code 04-security-mdm.md} §7). Точка недоверенная, но
 * координаты уже прошли валидацию в {@code LocationService}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeofenceMonitorService {

    private final DeviceRepository deviceRepository;
    private final DeviceLocationRepository locationRepository;
    private final GeofenceService geofenceService;
    private final GeofenceDeviceStateRepository stateRepository;
    private final AlertService alertService;
    private final AlertSettingsService alertSettingsService;
    /** Исполнение действий зоны (после коммита). */
    private final GeofenceActionExecutor actionExecutor;

    /**
     * Сколько подряд идущих точек должно подтвердить новую сторону, прежде чем применять
     * ДЕЙСТВИЯ (для алертов — сразу, одна точка). Защита от дрейфа GPS на границе зоны,
     * из-за которого необратимое действие могло бы сработать «на шуме».
     */
    static final int ACTION_CONFIRM_POINTS = 2;

    /**
     * Cooldown между действиями по паре (зона, устройство). Даже при подтверждённых
     * переходах туда-обратно действие не выполняется чаще, чем раз в этот интервал.
     */
    static final Duration ACTION_COOLDOWN = Duration.ofMinutes(5);

    /**
     * Проверяет положение устройства по всем применимым зонам.
     *
     * @param deviceId {@code devices.device_id}
     * @param lat      широта точки
     * @param lon      долгота точки
     * @param ts       время точки на устройстве (epoch millis), может быть {@code null}
     * @return число созданных оповещений (0, если переходов не было или оценка выключена)
     */
    @Transactional
    public int evaluateDevice(String deviceId, Double lat, Double lon, Long ts) {
        if (deviceId == null || lat == null || lon == null) return 0;
        if (!alertSettingsService.isGeofenceEnabled()) return 0;

        Optional<Device> deviceOpt = deviceRepository.findByDeviceId(deviceId);
        if (deviceOpt.isEmpty()) return 0;
        Device device = deviceOpt.get();

        int created = 0;
        for (Geofence zone : geofenceService.findApplicable(device)) {
            if (applyZone(device, zone, lat, lon, ts)) created++;
        }

        if (created > 0) {
            log.info("Geofence evaluation for device {}: {} alert(s) created", deviceId, created);
        }
        return created;
    }

    /**
     * Страховочный проход по всему парку (джоб): политика зон могла измениться,
     * а координаты давно не поступали (устройство offline).
     *
     * @return число созданных оповещений
     */
    @Transactional
    public int evaluateAll() {
        if (!alertSettingsService.isGeofenceEnabled()) {
            log.debug("Geofence monitor: evaluation disabled by settings");
            return 0;
        }

        // Только включённые зоны: джоб — страховочный проход по ДЕЙСТВУЮЩЕЙ политике.
        // (Раньше здесь был findAll() — выключенная зона срабатывала каждые 15 минут.)
        List<Geofence> zones = geofenceService.findEnabledEntities();
        if (zones.isEmpty()) {
            log.debug("Geofence monitor: no geofences configured");
            return 0;
        }

        int created = 0;
        for (Geofence zone : zones) {
            for (Device device : devicesForZone(zone)) {
                Optional<DeviceLocation> last = locationRepository
                        .findFirstByDeviceIdOrderByTsDesc(device.getDeviceId());
                if (last.isEmpty()) continue;
                if (applyZone(device, zone, last.get().getLat(), last.get().getLon(), last.get().getTs())) {
                    created++;
                }
            }
        }
        return created;
    }

    /** Устройства, попадающие под область применения зоны (группа/конфигурация). */
    private List<Device> devicesForZone(Geofence zone) {
        if (zone.getGroupId() != null && zone.getConfigurationId() != null) {
            // Устройство должно удовлетворять обоим условиям.
            return deviceRepository.findByGroupId(zone.getGroupId()).stream()
                    .filter(d -> zone.getConfigurationId().equals(d.getConfigurationId()))
                    .toList();
        }
        if (zone.getGroupId() != null) {
            return deviceRepository.findByGroupId(zone.getGroupId());
        }
        List<Device> byConfiguration = deviceRepository.findAllByConfigurationId(zone.getConfigurationId());
        return byConfiguration == null ? List.of() : byConfiguration;
    }

    /**
     * Сравнивает положение с сохранённым; при переходе создаёт оповещение и (для зон
     * с действиями) применяет действия после подтверждения N точками и cooldown.
     *
     * @return {@code true}, если оповещение создано
     */
    private boolean applyZone(Device device, Geofence zone, double lat, double lon, Long ts) {
        // Выключенная зона — не действующая политика: ни оповещений, ни действий.
        // Проверка обязательна именно здесь (а не только в выборке зон): «страховочный»
        // джоб ранее получал зоны без фильтра `enabled`, и выключенная зона срабатывала.
        if (!Boolean.TRUE.equals(zone.getEnabled())) {
            return false;
        }

        boolean inside = GeofenceEvaluator.contains(zone, lat, lon);
        Optional<GeofenceDeviceState> previous =
                stateRepository.findByGeofenceIdAndDeviceId(zone.getId(), device.getDeviceId());

        if (previous.isEmpty()) {
            // Первый замер по зоне: запоминаем положение, но не оповещаем (см. javadoc класса).
            stateRepository.save(toState(device, zone, inside, ts, 1, null));
            return false;
        }

        GeofenceDeviceState state = previous.get();
        boolean wasInside = Boolean.TRUE.equals(state.getInside());
        // У существовавших до V34 зон колонка actions = NULL → трактуем как «действий нет».
        List<GeofenceAction> zoneActions =
                zone.getActions() == null ? List.of() : zone.getActions();
        boolean hasActions = !zoneActions.isEmpty();

        if (wasInside == inside) {
            // Сторона не изменилась. Счётчик подтверждений нужен ТОЛЬКО зонам с действиями.
            if (!hasActions) return false;

            int confirmCount = incrementCount(state);
            LocalDateTime lastActionAt = state.getLastActionAt();
            String trigger = inside ? GeofenceAction.TRIGGER_ENTER : GeofenceAction.TRIGGER_EXIT;

            // Действие применяется РОВНО при достижении N подтверждений (переход уже зафиксирован
            // ранее первой точкой) — это защита от дрейфа GPS на границе.
            if (confirmCount == ACTION_CONFIRM_POINTS
                    && !GeofenceActionPolicy.applicable(zoneActions, trigger).isEmpty()) {
                boolean cooldownOk = lastActionAt == null
                        || Duration.between(lastActionAt, LocalDateTime.now()).compareTo(ACTION_COOLDOWN) >= 0;
                if (cooldownOk) {
                    // Записи (команда, флаги устройства) делаются здесь — в этой же транзакции,
                    // а публикация push уходит после коммита (см. GeofenceActionExecutor.planActions).
                    actionExecutor.planActions(zone, device.getDeviceId(), trigger);
                    lastActionAt = LocalDateTime.now();
                } else {
                    log.debug("Geofence {} action suppressed by cooldown for device {}",
                            zone.getId(), device.getDeviceId());
                }
            }
            stateRepository.save(toState(device, zone, inside, ts, confirmCount, lastActionAt));
            return false;
        }

        // Переход: оповещение — сразу (одна точка), это лишь уведомление.
        GeofenceTransition transition = inside
                ? GeofenceTransition.enter(zone, device.getDeviceId(), lat, lon, ts)
                : GeofenceTransition.exit(zone, device.getDeviceId(), lat, lon, ts);
        alertService.create(transition.alert());

        // Действие на этом замере НЕ применяем: ждём подтверждения N точками (см. выше).
        // Счётчик начинается с 1 (первая точка новой стороны).
        stateRepository.save(toState(device, zone, inside, ts, 1, state.getLastActionAt()));
        return true;
    }

    /** Инкремент счётчика подтверждений (с защитой от переполнения). */
    private static int incrementCount(GeofenceDeviceState state) {
        int current = state.getPendingInsideCount() == null ? 0 : state.getPendingInsideCount();
        return current >= 1000 ? current : current + 1;
    }

    private GeofenceDeviceState toState(Device device, Geofence zone, boolean inside, Long ts,
                                        int confirmCount, LocalDateTime lastActionAt) {
        GeofenceDeviceState state = stateRepository
                .findByGeofenceIdAndDeviceId(zone.getId(), device.getDeviceId())
                .orElseGet(GeofenceDeviceState::new);
        state.setGeofenceId(zone.getId());
        state.setDeviceId(device.getDeviceId());
        state.setInside(inside);
        state.setLastTs(ts);
        state.setPendingInsideCount(confirmCount);
        state.setLastActionAt(lastActionAt);
        return state;
    }
}
