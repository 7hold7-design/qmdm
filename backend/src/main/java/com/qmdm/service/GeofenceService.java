package com.qmdm.service;

import com.qmdm.dto.geofence.GeofenceAction;
import com.qmdm.dto.geofence.GeofenceDto;
import com.qmdm.dto.geofence.GeofencePoint;
import com.qmdm.model.Configuration;
import com.qmdm.model.Geofence;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.GeofenceDeviceStateRepository;
import com.qmdm.repository.GeofenceRepository;
import com.qmdm.service.geofence.GeofenceActionPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Геозоны: CRUD и валидация (B2).
 *
 * <p><b>Данные недоверенные</b> ({@code 04-security-mdm.md} §2): координаты, радиус и
 * вершины приходят из панели. Bean Validation покрывает диапазоны; здесь проверяется
 * <b>полнота набора полей под выбранный тип</b> — то, что аннотациями не выразить
 * (для {@code CIRCLE} нужны центр и радиус, для {@code POLYGON} — минимум 3 вершины,
 * и лишние поля не должны попадать в БД).
 *
 * <p>Удаление зоны каскадно снимает состояние «внутри/снаружи»: без зоны оно
 * смысла не имеет. Журнал оповещений {@code alerts} при этом <b>не</b> удаляется —
 * это история событий безопасности, она должна переживать удаление правила, которое
 * её породило ({@code 04-security-mdm.md} §7: восстановимость).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeofenceService {

    private final GeofenceRepository geofenceRepository;
    private final GeofenceDeviceStateRepository stateRepository;
    /** Для проверки действий: существование конфигурации и её {@code newServerUrl} (опасность). */
    private final ConfigurationRepository configurationRepository;

    @Transactional(readOnly = true)
    public List<GeofenceDto> findAll() {
        return geofenceRepository.findAll().stream()
                .map(GeofenceService::toDto)
                .collect(Collectors.toList());
    }

    /**
     * Включённые зоны (для оценочного джоба — ему нужна геометрия, а не DTO).
     *
     * <p><b>Почему только включённые.</b> Раньше джоб брал {@code findAll()} и оценивал в том
     * числе <b>выключенные</b> зоны (флаг {@code enabled} не проверялся) — выключенная зона
     * выдавала оповещения о переходе и могла исполнить действия. Джоб — это «страховочный
     * проход» по <b>действующей</b> политике, а выключенная зона политикой не является
     * (та же логика, что в {@link #findApplicable}).
     */
    @Transactional(readOnly = true)
    public List<Geofence> findEnabledEntities() {
        return geofenceRepository.findByEnabledTrue();
    }

    @Transactional(readOnly = true)
    public GeofenceDto findById(String id) {
        return toDto(geofenceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Геозона не найдена")));
    }

    @Transactional
    public GeofenceDto create(GeofenceDto request) {
        String name = normalizeName(request.getName());
        if (geofenceRepository.existsByName(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Геозона с таким названием уже существует");
        }

        Geofence entity = new Geofence();
        applyValidated(entity, request, name);
        Geofence saved = geofenceRepository.save(entity);
        log.info("Geofence created: id={} kind={} enabled={}", saved.getId(), saved.getKind(), saved.getEnabled());
        return toDto(saved);
    }

    @Transactional
    public GeofenceDto update(String id, GeofenceDto request) {
        Geofence entity = geofenceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Геозона не найдена"));

        String name = normalizeName(request.getName());
        if (!entity.getName().equals(name) && geofenceRepository.existsByNameAndIdNot(name, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Геозона с таким названием уже существует");
        }

        applyValidated(entity, request, name);
        // Смена границы/области применения обесценивает прежнее «внутри/снаружи»: иначе первая же
        // точка после правки дала бы ложное оповещение о переходе (было «внутри» старой зоны).
        int cleared = stateRepository.deleteByGeofenceId(id);
        if (cleared > 0) {
            log.info("Geofence {} updated: reset {} device state(s)", id, cleared);
        }
        return toDto(geofenceRepository.save(entity));
    }

    /**
     * Удаление зоны. Состояние «внутри/снаружи» снимается; журнал оповещений
     * сохраняется как история событий безопасности.
     */
    @Transactional
    public void delete(String id) {
        Geofence entity = geofenceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Геозона не найдена"));
        stateRepository.deleteByGeofenceId(id);
        geofenceRepository.delete(entity);
        log.info("Geofence deleted: id={} name={}", id, entity.getName());
    }

    /** Зоны, применимые к устройству: без привязки либо совпадающие по группе/конфигурации. */
    @Transactional(readOnly = true)
    public List<Geofence> findApplicable(com.qmdm.model.Device device) {
        if (device == null) return List.of();
        String groupId = device.getGroupId();
        String configurationId = device.getConfigurationId();
        List<Geofence> result = new ArrayList<>();
        for (Geofence g : geofenceRepository.findByEnabledTrue()) {
            // Пустое поле области применения = «любое» (устройство без группы попадает под зоны «для всех»).
            if (g.getGroupId() != null && !g.getGroupId().equals(groupId)) continue;
            if (g.getConfigurationId() != null && !g.getConfigurationId().equals(configurationId)) continue;
            result.add(g);
        }
        return result;
    }

    // ================= Валидация и маппинг =================

    private String normalizeName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите название зоны");
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    /** Копирует проверенные поля запроса в сущность (тип зоны влияет на набор полей). */
    private void applyValidated(Geofence entity, GeofenceDto request, String name) {
        String kind = request.getKind() == null ? "" : request.getKind().trim().toUpperCase();
        if (!Geofence.KIND_CIRCLE.equals(kind) && !Geofence.KIND_POLYGON.equals(kind)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Тип зоны: CIRCLE или POLYGON");
        }

        entity.setName(name);
        entity.setDescription(trimToNull(request.getDescription(), 1000));
        entity.setKind(kind);
        entity.setGroupId(trimToNull(request.getGroupId(), 255));
        entity.setConfigurationId(trimToNull(request.getConfigurationId(), 255));
        entity.setEnabled(request.getEnabled() == null || request.getEnabled());

        // Флаг опасных действий принимается только от ADMIN — иначе зона с «wipe» могла бы
        // быть создана ролью, которой такие операции запрещены (04-security-mdm.md §3.2).
        boolean requestedDangerous = request.getAllowDangerousActions() != null
                && request.getAllowDangerousActions();
        boolean allowDangerous = requestedDangerous && callerIsAdmin();
        entity.setAllowDangerousActions(allowDangerous);

        // Действия валидируются с учётом флага: опасное действие без разрешения зоны
        // отвергается сразу (400), а не сохраняется «мёртвым грузом».
        entity.setActions(validateActions(request.getActions(), allowDangerous));

        if (Geofence.KIND_CIRCLE.equals(kind)) {
            validateCircle(request);
            entity.setCenterLat(request.getCenterLat());
            entity.setCenterLon(request.getCenterLon());
            entity.setRadiusM(request.getRadiusM());
            // Полигональные поля сбрасываем: в БД не должно оставаться «мусора» от прежнего типа.
            entity.setPoints(null);
        } else {
            entity.setPoints(validatePolygon(request.getPoints()));
            entity.setCenterLat(null);
            entity.setCenterLon(null);
            entity.setRadiusM(null);
        }
    }

    private void validateCircle(GeofenceDto request) {
        Double lat = request.getCenterLat();
        Double lon = request.getCenterLon();
        Integer radius = request.getRadiusM();
        if (lat == null || lon == null || radius == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Для зоны-круга укажите центр (широта, долгота) и радиус");
        }
        if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Координаты центра вне допустимого диапазона");
        }
        if (radius < Geofence.MIN_RADIUS_M || radius > Geofence.MAX_RADIUS_M) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Радиус зоны: от " + Geofence.MIN_RADIUS_M + " до " + Geofence.MAX_RADIUS_M + " м");
        }
    }

    private List<GeofencePoint> validatePolygon(List<GeofencePoint> raw) {
        if (raw == null || raw.size() < Geofence.MIN_POLYGON_POINTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Для зоны-полигона нужно минимум " + Geofence.MIN_POLYGON_POINTS + " вершины");
        }
        if (raw.size() > Geofence.MAX_POLYGON_POINTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Полигон: не более " + Geofence.MAX_POLYGON_POINTS + " вершин");
        }
        List<GeofencePoint> points = new ArrayList<>(raw.size());
        for (GeofencePoint p : raw) {
            if (p == null || p.getLat() == null || p.getLon() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "У вершины полигона должны быть широта и долгота");
            }
            if (p.getLat() < -90 || p.getLat() > 90 || p.getLon() < -180 || p.getLon() > 180) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Координаты вершины вне допустимого диапазона");
            }
            points.add(new GeofencePoint(p.getLat(), p.getLon()));
        }
        return points;
    }

    // ================= Действия геозоны =================

    /**
     * Валидирует и нормализует список действий (недоверенный ввод, {@code 04-security-mdm.md} §2).
     *
     * <p>Проверяется: допустимость триггера и типа; наличие поля, специфичного для типа;
     * существование целевой конфигурации; допустимость типа команды; право на опасное действие
     * (роль ADMIN). Любая ошибка → {@code 400}/{@code 403}; «сырые» строки не сохраняются.
     */
    private List<GeofenceAction> validateActions(List<GeofenceAction> raw, boolean allowDangerous) {
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        if (raw.size() > 10) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Действий в зоне: не более 10");
        }

        boolean admin = callerIsAdmin();
        List<GeofenceAction> result = new ArrayList<>(raw.size());
        for (GeofenceAction a : raw) {
            if (a == null) continue;
            result.add(validateAction(a, admin, allowDangerous));
        }
        return result;
    }

    private GeofenceAction validateAction(GeofenceAction a, boolean admin, boolean allowDangerous) {
        String trigger = a.getTrigger() == null ? "" : a.getTrigger().trim().toUpperCase();
        if (!GeofenceActionPolicy.isValidTrigger(trigger)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Триггер действия: ENTER или EXIT");
        }
        String type = a.getActionType() == null ? "" : a.getActionType().trim().toUpperCase();
        if (!GeofenceActionPolicy.VALID_ACTION_TYPES.contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестный тип действия: " + a.getActionType());
        }

        GeofenceAction cleaned = new GeofenceAction();
        cleaned.setTrigger(trigger);
        cleaned.setActionType(type);
        cleaned.setEnabled(a.getEnabled() == null || a.getEnabled());
        cleaned.setDelaySeconds(normalizeDelay(a.getDelaySeconds()));

        boolean targetHasNewServerUrl = false;
        switch (type) {
            case GeofenceAction.TYPE_ASSIGN_CONFIGURATION -> {
                String configId = trimToNull(a.getConfigurationId(), 255);
                if (configId == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Для назначения конфигурации укажите configurationId");
                }
                Configuration target = configurationRepository.findById(configId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Конфигурация не найдена"));
                targetHasNewServerUrl = target.getNewServerUrl() != null && !target.getNewServerUrl().isBlank();
                cleaned.setConfigurationId(configId);
            }
            case GeofenceAction.TYPE_SEND_COMMAND -> {
                String cmdRaw = trimToNull(a.getCommandType(), 64);
                if (GeofenceActionPolicy.parseCommandType(cmdRaw) == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Неизвестный тип команды: " + a.getCommandType());
                }
                cleaned.setCommandType(cmdRaw.toUpperCase());
                cleaned.setParameters(a.getParameters());
            }
            case GeofenceAction.TYPE_SEND_PUSH -> {
                String messageType = trimToNull(a.getMessageType(), 64);
                if (messageType == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Для push-действия укажите messageType");
                }
                cleaned.setMessageType(messageType);
            }
            case GeofenceAction.TYPE_LOCK_SCREEN ->
                    cleaned.setLockMessage(trimToNull(a.getLockMessage(), 255));
            default -> { /* UNLOCK_SCREEN / ENABLE_KIOSK / DISABLE_KIOSK — только триггер и тип */ }
        }

        // Право на опасное действие: сначала роль (403), затем флаг зоны (400).
        // Так сообщение об ошибке объясняет ПРИЧИНУ, а не просто «нельзя».
        boolean dangerous = GeofenceActionPolicy.DANGEROUS.equals(
                GeofenceActionPolicy.classify(cleaned, targetHasNewServerUrl));
        if (dangerous && !admin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Опасное действие доступно только администратору: " + GeofenceActionPolicy.describe(cleaned));
        }
        if (dangerous && !allowDangerous) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Разрешите «опасные действия» для зоны, иначе действие отвергается: "
                            + GeofenceActionPolicy.describe(cleaned));
        }
        return cleaned;
    }

    /** Задержка: 0..3600 с (иначе 0) — защита от «спящих» задержек. */
    private static Integer normalizeDelay(Integer raw) {
        if (raw == null || raw < 0) return 0;
        return Math.min(raw, 3600);
    }

    /** Есть ли у вызывающего роль ADMIN (для опасных действий в зоне). */
    private static boolean callerIsAdmin() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) return false;
            return auth.getAuthorities().stream()
                    .anyMatch(g -> "ROLE_ADMIN".equals(g.getAuthority()));
        } catch (Exception e) {
            return false;
        }
    }

    private static String trimToNull(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    /** Сущность → DTO (поля запроса и ответа совпадают — см. {@code 03-api-contracts.md} §5). */
    public static GeofenceDto toDto(Geofence e) {
        GeofenceDto d = new GeofenceDto();
        d.setId(e.getId());
        d.setName(e.getName());
        d.setDescription(e.getDescription());
        d.setKind(e.getKind());
        d.setCenterLat(e.getCenterLat());
        d.setCenterLon(e.getCenterLon());
        d.setRadiusM(e.getRadiusM());
        d.setPoints(e.getPoints());
        d.setGroupId(e.getGroupId());
        d.setConfigurationId(e.getConfigurationId());
        d.setEnabled(e.getEnabled());
        d.setActions(e.getActions() == null ? new ArrayList<>() : e.getActions());
        d.setAllowDangerousActions(e.getAllowDangerousActions() != null && e.getAllowDangerousActions());
        d.setCreatedAt(e.getCreatedAt());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}
