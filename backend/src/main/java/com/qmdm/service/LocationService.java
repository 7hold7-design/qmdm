package com.qmdm.service;

import com.qmdm.config.MdmMetrics;
import com.qmdm.dto.hmdm.LocationItem;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceLocation;
import com.qmdm.repository.DeviceLocationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.dto.location.DeviceLocationDto;
import com.qmdm.dto.location.SnappedTrackDto;
import com.qmdm.service.location.TrackSpeedFilter;
import com.qmdm.service.location.TrackSpikeFilter;
import com.qmdm.service.location.TrackMedianOutlierFilter;
import com.qmdm.service.location.TrackAccuracyFilter;
import com.qmdm.service.location.TrackSmoothingFilter;
import com.qmdm.service.matching.MapMatchingService;
import com.qmdm.service.matching.MatchedTrack;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    /**
     * Минимальная доля привязанных точек трека, при которой линию показывают.
     *
     * <p><b>Почему доля, а не уверенность движка.</b> Измерено на стенде (2026-11-28):
     * <ul>
     *   <li>три редкие точки (по ~480 м) → {@code confidence = 0.98};</li>
     *   <li>плотный трек (40 точек по ~25 м) → {@code confidence = 0}, хотя привязано 36 из 40;</li>
     *   <li>реальный трек устройства (181 точка, раз в минуту) → {@code confidence = 0},
     *       привязано 168 из 181, геометрия 502 + 190 вершин.</li>
     * </ul>
     * Уверенность OSRM резко падает именно на <b>плотных</b> треках, а данные устройств —
     * плотные (точка раз в минуту плюс дрожание GPS). Гейт по уверенности выключил бы функцию
     * на реальных данных, ничего не улучшив. Поэтому порог считается по доле точек, легших
     * на дороги, а уверенность остаётся <b>информационной</b> — панель её показывает.
     * Отсекается то, что действительно бессмысленно рисовать: большая часть трека — вне дорог.
     */
    public static final double MIN_MATCHED_FRACTION = 0.5;

    /** Жёсткий предел чтения строк из БД под трек (защита от «залива», см. 04-security-mdm.md §2.3). */
    static final int MAX_TRACK_SAMPLES = 20_000;

    /** Минимальная допустимая метка времени точки: 2000-01-01T00:00:00Z. */
    private static final long MIN_TS = 946684800000L;

    /** Допустимый «забег» в будущее для метки времени устройства. */
    private static final long MAX_FUTURE_SKEW_MS = 5 * 60 * 1000L;

    /**
     * Разумный предел радиуса точности фикса (метры). Значения выше — заведомо мусор
     * (городской GPS даёт метры, десятки метров в худшем случае; 10 км — «фикса нет»),
     * поэтому такое значение отбрасывается, а не портит статистику и привязку.
     */
    static final double MAX_ACCURACY_M = 10_000d;

    /** Разумный предел скорости провайдера (м/с): 250 ≈ 900 км/ч. */
    static final double MAX_SPEED_MS = 250d;

    private final DeviceLocationRepository locationRepository;
    private final DeviceRepository deviceRepository;
    private final DomainEventPublisher eventPublisher;
    /** Оценка геозон (B2) при поступлении координат: переход границы → оповещение. */
    private final GeofenceMonitorService geofenceMonitorService;
    /** Бизнес-метрики (G7): телеметрия — для дашборда. */
    private final MdmMetrics metrics;
    /** Привязка трека к дорогам (map matching): представление, а не источник истины. */
    private final MapMatchingService mapMatchingService;
    /** Настройки привязки: включено, профиль, радиус привязки точки. */
    private final TrackMatchingSettingsService trackMatchingSettings;
    /** Кэш привязанных треков: движок не должен вызываться на каждое открытие карточки. */
    private final SnappedTrackCache snappedTrackCache = new SnappedTrackCache();

    /** Настройки геолокации/трека (пороги) — из панели (`app_settings`), без пересборки. */
    private final LocationSettingsService locationSettingsService;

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
            // Метаданные фикса санитизируются ОТДЕЛЬНО от координаты: неверная точность/
            // скорость/курс не делает измерение недействительным, поэтому координата
            // сохраняется, а подозрительное значение просто не записывается (null).
            e.setAccuracy(sanitizeAccuracy(it.getAccuracy()));
            e.setSpeed(sanitizeSpeed(it.getSpeed()));
            e.setBearing(sanitizeBearing(it.getBearing()));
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
        // G7: метрика принятой телеметрии (локации) — для дашборда.
        metrics.locationsIngested(entities.size());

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

    /**
     * Точность фикса, метры. {@code null} — если значение отсутствует, не конечное (NaN),
     * отрицательное или неправдоподобно большое (см. {@link #MAX_ACCURACY_M}).
     *
     * <p>Округление до 0.1 м: провайдер отдаёт доли метра, а точнее 10 см GPS не измеряет.
     */
    static Double sanitizeAccuracy(Double accuracy) {
        if (accuracy == null || !Double.isFinite(accuracy)) return null;
        if (accuracy <= 0d || accuracy > MAX_ACCURACY_M) return null;
        return Math.round(accuracy * 10d) / 10d;
    }

    /** Скорость провайдера, м/с. {@code null} — если отсутствует, не конечная, отрицательная или > предела. */
    static Double sanitizeSpeed(Double speed) {
        if (speed == null || !Double.isFinite(speed)) return null;
        if (speed < 0d || speed > MAX_SPEED_MS) return null;
        return Math.round(speed * 100d) / 100d;
    }

    /**
     * Курс, градусы. Любое конечное значение приводится к диапазону {@code [0, 360)}:
     * «−30°» и «390°» — это тот же курс, и отбрасывать их нет смысла.
     */
    static Double sanitizeBearing(Double bearing) {
        if (bearing == null || !Double.isFinite(bearing)) return null;
        double normalized = ((bearing % 360d) + 360d) % 360d;
        return Math.round(normalized * 10d) / 10d;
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
        long[] window = validateTrackWindow(from, to);
        int limit = Math.min(Math.max(maxPoints, MIN_TRACK_POINTS), MAX_TRACK_POINTS);

        List<DeviceLocation> rows = readTrackRows(deviceId, window[0], window[1]);
        if (rows.isEmpty()) return List.of();

        List<DeviceLocationDto> points = rows.stream().map(DeviceLocationDto::fromEntity).toList();
        return points.size() > limit ? downsample(points, limit) : points;
    }

    /**
     * Границы периода трека: обязательны, в правильном порядке и не шире
     * {@link #MAX_TRACK_WINDOW_DAYS} суток.
     *
     * <p>Общая проверка для D16 (исходный трек) и D16a (привязка к дорогам): иначе два
     * «трековых» эндпоинта начали бы расходиться в поведении на одном и том же вводе.
     *
     * @return {@code [fromMs, toMs]}
     * @throws ResponseStatusException 400 при отсутствии границ, обратном порядке или широком периоде
     */
    private long[] validateTrackWindow(OffsetDateTime from, OffsetDateTime to) {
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
        if (toMs - fromMs > MAX_TRACK_WINDOW_DAYS * 24L * 60L * 60L * 1000L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Requested period is too wide (max " + MAX_TRACK_WINDOW_DAYS + " days)");
        }
        return new long[]{fromMs, toMs};
    }

    /**
     * Точки периода (по {@code ts}, по возрастанию) с жёстким капом строк.
     *
     * <p>Кап — защита от «залива» БД ({@code 04-security-mdm.md} §2.3): период может быть
     * широким, а число точек — произвольным, поэтому читаем не более
     * {@link #MAX_TRACK_SAMPLES} строк.
     */
    private List<DeviceLocation> readTrackRows(String deviceId, long fromMs, long toMs) {
        long total = locationRepository.countByDeviceIdAndTsBetween(deviceId, fromMs, toMs);
        if (total == 0) return List.of();
        int fetch = (int) Math.min(total, MAX_TRACK_SAMPLES);
        List<DeviceLocation> rows = locationRepository.findByDeviceIdAndTsBetweenOrderByTsAsc(
                deviceId, fromMs, toMs, PageRequest.of(0, fetch));
        // Скоростной фильтр: убираем точки-«телепорты» из отображения (см. TrackSpeedFilter).
        // Порог — из настроек панели (app_settings), 0 = фильтр отключён.
        List<DeviceLocation> withoutTeleports =
                TrackSpeedFilter.dropImplausibleSpeeds(rows, locationSettingsService.getMaxPlausibleSpeedMps());
        // Фильтр одиночных «выбросов» (языки GPS) — тоже только для отображения (см. TrackSpikeFilter).
        List<DeviceLocation> withoutSpikes = TrackSpikeFilter.dropIsolatedSpikes(withoutTeleports,
                locationSettingsService.getTrackSpikeMinDeviationM());
        // Робастный фильтр «самосогласованных» выбросов по локальной медианной базе (см. TrackMedianOutlierFilter).
        List<DeviceLocation> withoutOutliers = TrackMedianOutlierFilter.dropByLocalBaseline(withoutSpikes,
                locationSettingsService.getTrackMedianOutlierM());
        // Фильтр грубых фиксов по точности (accuracy) — только для отображения (см. TrackAccuracyFilter).
        // Убирает «языки» от неточных фиксов, которые не ловят скоростной/spike/медианный фильтры.
        List<DeviceLocation> withoutCoarse = TrackAccuracyFilter.dropCoarseFixes(withoutOutliers,
                locationSettingsService.getTrackMaxAccuracyM());
        // α–β сглаживание линии («дрожание» GPS) — только представление (см. TrackSmoothingFilter).
        // Уровень из настроек панели (0 — выключено); сырые точки в БД не меняются.
        return TrackSmoothingFilter.smooth(withoutCoarse, locationSettingsService.getTrackSmoothLevel());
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

    // ================= Привязка трека к дорогам (D16a) =================

    /**
     * Трек устройства с привязкой к дорожной сети.
     *
     * <p><b>Что здесь принципиально.</b>
     * <ul>
     *   <li>привязка вызывается по <b>полному</b> треку (до {@link #MAX_TRACK_SAMPLES}),
     *       а не по прореженному: прореживание «по индексу» выкидывает повороты, и
     *       привязанная линия уехала бы с дороги;</li>
     *   <li>любая невозможность привязки — это ответ {@code source=RAW} <b>с причиной</b>,
     *       а не ошибка: панель рисует исходный трек, администратор понимает почему;</li>
     *   <li>результат кэшируется в памяти инстанса: движок — внешний процесс, и панель
     *       открывает карточку с переключением периодов/профиля.</li>
     * </ul>
     *
     * @param deviceId          deviceId устройства (не UUID)
     * @param from              начало периода (включительно)
     * @param to                конец периода (включительно)
     * @param requestedProfile  профиль движения из запроса (может быть {@code null} — берётся из настроек)
     * @return привязанный трек либо исходный с причиной (см. {@code 03-api-contracts.md} D16a)
     * @throws ResponseStatusException 400 при некорректных границах периода
     */
    @Transactional(readOnly = true)
    public SnappedTrackDto getSnappedTrack(String deviceId, OffsetDateTime from, OffsetDateTime to,
                                           String requestedProfile) {
        long[] window = validateTrackWindow(from, to);
        String profile = TrackMatchingSettingsService.normalizeProfile(
                requestedProfile != null ? requestedProfile : trackMatchingSettings.getProfile());

        List<DeviceLocation> rows = readTrackRows(deviceId, window[0], window[1]);

        if (!trackMatchingSettings.isEnabled()) {
            return SnappedTrackDto.raw(profile, "Привязка к дорогам выключена в настройках",
                    window[0], window[1], rows.size());
        }
        if (rows.size() < MIN_TRACK_POINTS) {
            return SnappedTrackDto.raw(profile, "Недостаточно точек за период для привязки",
                    window[0], window[1], rows.size());
        }

        String cacheKey = buildSnappedCacheKey(deviceId, window, profile);
        Optional<SnappedTrackDto> cached = snappedTrackCache.get(cacheKey);
        if (cached.isPresent()) return cached.get();

        Optional<MatchedTrack> matched =
                mapMatchingService.match(rows, profile, trackMatchingSettings.getMaxRadiusM());

        // Линию показываем, только если на дороги легла существенная часть точек:
        // «привязано 168 из 181» — это привязка, «3 из 100» — мусор. Уверенность движка
        // для отбора не годится: на плотных треках OSRM отдаёт 0 (см. MIN_MATCHED_FRACTION).
        MatchedTrack track = matched.orElse(null);
        boolean usable = matchedFraction(track) >= MIN_MATCHED_FRACTION;
        metrics.mapMatching(usable);

        SnappedTrackDto result = usable
                ? SnappedTrackDto.snapped(track, profile, window[0], window[1])
                : SnappedTrackDto.raw(profile, rawReason(track), window[0], window[1], rows.size());

        if (SnappedTrackDto.SOURCE_SNAPPED.equals(result.getSource())) {
            snappedTrackCache.put(cacheKey, result);
        }
        return result;
    }

    /**
     * Причина, по которой панель получает исходный трек — словами и без технических деталей.
     *
     * <p>Различать эти два случая обязательно: «движок не ответил» и «движок ответил, но
     * на дороги легла лишь часть точек» — разные проблемы и разные действия администратора
     * (первая — эксплуатация движка, вторая — качество данных трека: выбросы, отсутствие
     * дорог в датасете, слишком большой интервал между точками).
     */
    private static String rawReason(MatchedTrack track) {
        if (track == null) {
            return "Движок привязки недоступен или подходящей дороги не найдено; показан исходный трек";
        }
        return "К дорогам привязано мало точек (" + track.getMatchedPoints() + " из "
                + track.getTotalPoints() + ") — показан исходный трек";
    }

    /**
     * Доля точек трека, легших на дороги ({@code matchedPoints / totalPoints}).
     *
     * <p>Защита от деления на ноль: ответ движка может прийти с нулевым {@code totalPoints}
     * (пустой трек), и тогда доля — 0, то есть линия не показывается.
     */
    static double matchedFraction(MatchedTrack track) {
        if (track == null || track.getTotalPoints() <= 0) return 0d;
        return (double) track.getMatchedPoints() / track.getTotalPoints();
    }

    /**
     * Ключ кэша. Окно округляется до 5 минут: для пресетов панели («последние N часов»)
     * границы пересчитываются на каждый запрос, поэтому «точный» ключ дрожал бы и кэш
     * не работал бы вовсе.
     */
    private static String buildSnappedCacheKey(String deviceId, long[] window, String profile) {
        long bucket = 5L * 60L * 1000L;
        return deviceId + "|" + (window[0] / bucket) + "|" + (window[1] / bucket) + "|" + profile;
    }

    /**
     * Ограниченный кэш привязанных треков (в памяти инстанса).
     *
     * <p>Почему не {@code @Cacheable}: в проекте нет {@code spring-boot-starter-cache}, а
     * ограниченный LRU с TTL решает задачу без новой зависимости. Кадры/точки здесь
     * не «накапливаются»: записи вытесняются по LRU и живут не дольше TTL.
     */
    private static final class SnappedTrackCache {

        private static final int MAX_ENTRIES = 128;
        private static final long TTL_MS = 5L * 60L * 1000L;

        private final Map<String, Entry> entries = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
                return size() > MAX_ENTRIES;
            }
        };

        synchronized Optional<SnappedTrackDto> get(String key) {
            Entry entry = entries.get(key);
            if (entry == null) return Optional.empty();
            if (System.currentTimeMillis() - entry.createdAt > TTL_MS) {
                entries.remove(key);
                return Optional.empty();
            }
            return Optional.of(entry.value);
        }

        synchronized void put(String key, SnappedTrackDto value) {
            entries.put(key, new Entry(value, System.currentTimeMillis()));
        }

        private static final class Entry {
            private final SnappedTrackDto value;
            private final long createdAt;

            private Entry(SnappedTrackDto value, long createdAt) {
                this.value = value;
                this.createdAt = createdAt;
            }
        }
    }
}
