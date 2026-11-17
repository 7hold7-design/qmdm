package com.qmdm.service;

import com.qmdm.dto.hmdm.LocationItem;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceLocation;
import com.qmdm.repository.DeviceLocationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.dto.location.DeviceLocationDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Геолокация устройства (техдолг №19).
 *
 * <p>Данные приходят из публичного контура {@code /rest/**} и считаются недоверенными:
 * <ul>
 *   <li>устройство должно существовать в БД (иначе 403 — не создаём «по умолчанию»);</li>
 *   <li>координаты в диапазонах [-90,90] / [-180,180];</li>
 *   <li>время точки — разумное (не из будущего, не до 2000 г.);</li>
 *   <li>размер пачки ограничен ({@link #MAX_BATCH}) — защита от «залива» БД.</li>
 * </ul>
 * См. {@code 04-security-mdm.md} §2.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocationService {

    /** Максимум точек за один запрос (защита от DoS; клиент шлёт пачки по 10). */
    public static final int MAX_BATCH = 500;

    /** Максимальная ширина периода трека (суток) — ограничение «тяжёлых» выборок. */
    public static final int MAX_TRACK_WINDOW_DAYS = 31;

    /** Минимум точек трека (меньше — не имеет смысла для линии). */
    public static final int MIN_TRACK_POINTS = 2;

    /** Максимум точек трека, отдаваемых панели (после прореживания). */
    public static final int MAX_TRACK_POINTS = 2000;

    /** Жёсткий предел чтения строк из БД под трек (защита от «залива», см. 04-security-mdm.md §2.3). */
    static final int MAX_TRACK_SAMPLES = 20_000;

    /** Минимальная допустимая метка времени точки: 2000-01-01T00:00:00Z. */
    private static final long MIN_TS = 946684800000L;

    /** Допустимый «забег» в будущее для метки времени устройства. */
    private static final long MAX_FUTURE_SKEW_MS = 5 * 60 * 1000L;

    private final DeviceLocationRepository locationRepository;
    private final DeviceRepository deviceRepository;
    private final DomainEventPublisher eventPublisher;
    /** Оценка геозон (B2) при поступлении координат: переход границы → оповещение. */
    private final GeofenceMonitorService geofenceMonitorService;

    /**
     * Сохраняет точки геолокации, пришедшие от устройства.
     *
     * @param number идентификатор устройства из URL ({@code {number}} = devices.device_id)
     * @param items  список точек (может быть пустым)
     * @return число сохранённых (прошедших валидацию) записей
     * @throws ResponseStatusException 403, если устройство неизвестно; 400, если пачка больше {@link #MAX_BATCH}
     */
    @Transactional
    public int saveFromDevice(String number, List<LocationItem> items) {
        if (items == null || items.isEmpty()) return 0;

        if (items.size() > MAX_BATCH) {
            log.warn("Rejected location batch for device {}: {} items exceeds limit {}",
                     number, items.size(), MAX_BATCH);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Location batch too large (max " + MAX_BATCH + " items)");
        }

        Device device = deviceRepository.findByDeviceId(number)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Device is not registered: " + number));

        long now = System.currentTimeMillis();
        List<DeviceLocation> entities = new ArrayList<>(items.size());
        int invalid = 0;

        for (LocationItem it : items) {
            if (!isValid(it, now)) {
                invalid++;
                continue;
            }
            DeviceLocation e = new DeviceLocation();
            e.setDeviceId(device.getDeviceId());
            e.setLat(it.getLat());
            e.setLon(it.getLon());
            e.setTs(it.getTimestamp());
            entities.add(e);
        }

        if (entities.isEmpty()) {
            log.warn("No valid location points for device {} ({} rejected)", number, invalid);
            return 0;
        }

        locationRepository.saveAll(entities);
        log.debug("Saved {} location points from device {} ({} rejected)",
                  entities.size(), number, invalid);
        eventPublisher.locationCreated(number, entities.size());

        // Геозоны (B2): оцениваем по ПОСЛЕДНЕЙ точке пачки — она отражает актуальное
        // положение; промежуточные точки одной пачки дали бы «дребезг» переходов.
        evaluateGeofences(device.getDeviceId(), entities);

        return entities.size();
    }

    /**
     * Проверка геозон по последней валидной точке пачки.
     *
     * <p><b>Почему здесь и почему в try/catch.</b> Приём координат — критичный путь
     * контура устройств: сбой оценки зон (или отправки во внешний канал) не должен
     * приводить к ошибке у устройства и потере данных. Оповещения — вторичны
     * (по аналогии с {@code AuditService} и {@code DomainEventPublisher}).
     */
    private void evaluateGeofences(String deviceId, List<DeviceLocation> entities) {
        try {
            DeviceLocation last = entities.get(entities.size() - 1);
            geofenceMonitorService.evaluateDevice(deviceId, last.getLat(), last.getLon(), last.getTs());
        } catch (Exception ex) {
            log.warn("Geofence evaluation failed for device {}: {}", deviceId, ex.getMessage());
        }
    }

    private boolean isValid(LocationItem it, long now) {
        if (it == null || it.getLat() == null || it.getLon() == null || it.getTimestamp() == null) return false;
        double lat = it.getLat();
        double lon = it.getLon();
        if (lat < -90.0 || lat > 90.0) return false;
        if (lon < -180.0 || lon > 180.0) return false;
        // (0,0) — «нулевой остров», почти всегда признак отсутствия фикса GPS
        if (lat == 0.0 && lon == 0.0) return false;
        long ts = it.getTimestamp();
        if (ts < MIN_TS) return false;
        return ts <= now + MAX_FUTURE_SKEW_MS;
    }

    // ================= Панель =================

    @Transactional(readOnly = true)
    public Page<DeviceLocationDto> getHistory(String deviceId, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 500));
        return locationRepository.findByDeviceIdOrderByTsDesc(deviceId, pageable)
                .map(DeviceLocationDto::fromEntity);
    }

    @Transactional(readOnly = true)
    public DeviceLocationDto getLatest(String deviceId) {
        return locationRepository.findFirstByDeviceIdOrderByTsDesc(deviceId)
                .map(DeviceLocationDto::fromEntity)
                .orElse(null);
    }

    /**
     * Трек устройства за период (для карты панели).
     *
     * <p>Фильтр — по времени точки на устройстве ({@code ts}), порядок — возрастание:
     * именно в этом порядке строится ломаная трека. Диапазон ограничен
     * {@link #MAX_TRACK_WINDOW_DAYS} сутками, число точек — {@code maxPoints}
     * (прореживание равномерным шагом с сохранением первой и последней точки).
     * См. {@code 03-api-contracts.md} §4.2 (D16).
     *
     * @param deviceId  deviceId устройства (не UUID)
     * @param from      начало периода (включительно)
     * @param to        конец периода (включительно)
     * @param maxPoints желаемое число точек (клампится в [{@link #MIN_TRACK_POINTS}, {@link #MAX_TRACK_POINTS}])
     * @return точки трека, отсортированные по {@code ts} по возрастанию
     * @throws ResponseStatusException 400 при отсутствии/перестановке границ или слишком широком периоде
     */
    @Transactional(readOnly = true)
    public List<DeviceLocationDto> getTrack(String deviceId, OffsetDateTime from, OffsetDateTime to,
                                            int maxPoints) {
        if (from == null || to == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Parameters 'from' and 'to' are required (ISO-8601)");
        }
        long fromMs = from.toInstant().toEpochMilli();
        long toMs = to.toInstant().toEpochMilli();
        if (fromMs > toMs) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Parameter 'from' must not be later than 'to'");
        }
        long windowMs = toMs - fromMs;
        if (windowMs > MAX_TRACK_WINDOW_DAYS * 24L * 60L * 60L * 1000L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Requested period is too wide (max " + MAX_TRACK_WINDOW_DAYS + " days)");
        }

        int limit = Math.min(Math.max(maxPoints, MIN_TRACK_POINTS), MAX_TRACK_POINTS);
        long total = locationRepository.countByDeviceIdAndTsBetween(deviceId, fromMs, toMs);
        if (total == 0) return List.of();

        // Защита от «залива» (DoS): читаем не более MAX_TRACK_SAMPLES строк даже если период широкий.
        int fetch = (int) Math.min(total, MAX_TRACK_SAMPLES);
        Pageable pageable = PageRequest.of(0, fetch);
        List<DeviceLocation> rows =
                locationRepository.findByDeviceIdAndTsBetweenOrderByTsAsc(deviceId, fromMs, toMs, pageable);

        List<DeviceLocationDto> points = rows.stream().map(DeviceLocationDto::fromEntity).toList();
        return total > limit ? downsample(points, limit) : points;
    }

    /**
     * Равномерное прореживание трека: результат содержит не более {@code limit} точек,
     * первая и последняя точки исходного ряда сохраняются (границы периода не теряются).
     */
    private List<DeviceLocationDto> downsample(List<DeviceLocationDto> points, int limit) {
        int size = points.size();
        if (size <= limit) return points;

        List<DeviceLocationDto> result = new ArrayList<>(limit);
        double step = (double) (size - 1) / (limit - 1);
        int previousIdx = -1;
        for (int i = 0; i < limit - 1; i++) {
            int idx = (int) Math.round(i * step);
            if (idx != previousIdx) {
                result.add(points.get(idx));
                previousIdx = idx;
            }
        }
        if (previousIdx != size - 1) {
            result.add(points.get(size - 1));
        }
        log.debug("Downsampled track from {} to {} points (step {})", size, result.size(), step);
        return result;
    }
}
