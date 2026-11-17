package com.qmdm.service;

import com.qmdm.dto.geofence.GeofenceDto;
import com.qmdm.dto.geofence.GeofencePoint;
import com.qmdm.model.Geofence;
import com.qmdm.repository.GeofenceDeviceStateRepository;
import com.qmdm.repository.GeofenceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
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

    @Transactional(readOnly = true)
    public List<GeofenceDto> findAll() {
        return geofenceRepository.findAll().stream()
                .map(GeofenceService::toDto)
                .collect(Collectors.toList());
    }

    /** Сущности зон (для оценочного джоба — ему нужна геометрия, а не DTO). */
    @Transactional(readOnly = true)
    public List<Geofence> findAllEntities() {
        return geofenceRepository.findAll();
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
        d.setCreatedAt(e.getCreatedAt());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}
