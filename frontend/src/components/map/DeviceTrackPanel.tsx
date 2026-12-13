import { lazy, Suspense, useMemo, useState } from 'react';
import { useParams } from 'react-router';
import { MapPin, Route, AlertTriangle, ShieldCheck, RefreshCw } from 'lucide-react';
import { useDeviceTrack, useSnappedTrack } from '../../api/locations';
import { useMapConfig } from '../../api/settings';
import { useTrackMatchingSettings } from '../../api/trackMatchingSettings';
import { buildPointMapHref } from '../../config/map';
import { useGeofences } from '../../api/geofences';
import { circleToPolygon, closeRing, polygonFeature } from '../../utils/geo';
import TrackRangePicker from './TrackRangePicker';
import TrackLegend from './TrackLegend';

/**
 * Карта подгружается динамически: движок MapLibre (~1 МБ) нужен только на вкладке
 * геолокации, а не на всех страницах панели. `import type` ниже стирается при сборке,
 * поэтому тип слоя не тянет модуль в основной чанк.
 */
const LocationMap = lazy(() => import('./LocationMap'));
import {
  toLngLats,
  prepareTrack,
  trackSummary,
  latestAccuracyPoint,
  trackSegmentFeatures,
  trackPointFeatures,
  trackStopFeatures,
  snappedRunFeatures,
  formatDistance,
  formatDuration,
  formatSpeed,
  DEFAULT_TRACK_SELECTION,
} from '../../utils/track';
import {
  applicableGeofences,
  geofenceGeometryLabel,
  geofenceTooltip,
} from '../../utils/geofence';
import type { DeviceScope } from '../../utils/geofence';
import type { GeofenceOverlay } from './LocationMap';
import type { TrackProfile, TrackSelection } from '../../types';

/**
 * Карта трека устройства за выбранный период (вкладка «Геолокация»).
 *
 * Данные берутся из `GET /api/devices/{deviceId}/locations/track` (контракт D16):
 * точки отдаются сервером по возрастанию `ts` и уже прорежены до `maxPoints`.
 * Живое обновление — через SSE (`location.created`), поэтому собственный
 * поллинг здесь не нужен (оставлен редкий `refetchInterval` как страховка).
 *
 * Вынесен из `DeviceDetail` отдельным компонентом: там уже много логики,
 * а карта требует собственного состояния периода и жизненного цикла MapLibre.
 */

export interface DeviceTrackPanelProps {
  /** deviceId устройства (не UUID): по нему строится запрос трека. */
  deviceId: string;
  /** Последняя известная точка (`ts`, epoch ms) — используется как правый край диапазона. */
  latestTs?: number | null;
  /** Максимум точек трека, запрашиваемых у сервера. */
  maxPoints?: number;
  /**
   * Область применения устройства (группа/конфигурация). По ней выбираются геозоны,
   * которые реально влияют на оповещения (B2.5) — тем же правилом, что на сервере
   * (`GeofenceService.findApplicable`).
   */
  scope?: DeviceScope;
}

const STAT_CLASS = 'flex-1 min-w-[7rem] bg-gray-50 rounded-lg px-3 py-2';
const STAT_LABEL = 'text-[10px] font-medium text-gray-500 uppercase tracking-wide';
const STAT_VALUE = 'text-sm font-semibold text-gray-900 mt-0.5';

/** Тумблер обработки трека: обработка показывается явно, а не применяется «молча». */
interface TrackToggleProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label: string;
  /** Недоступен (например, привязка выключена на сервере) — чтобы клик не «исчезал». */
  disabled?: boolean;
}

function TrackToggle({ checked, onChange, label, disabled = false }: TrackToggleProps) {
  return (
    <label
      className={`inline-flex items-center space-x-2 text-xs ${
        disabled ? 'text-gray-400 cursor-not-allowed' : 'text-gray-600 cursor-pointer'
      }`}
    >
      <input
        type="checkbox"
        checked={checked}
        disabled={disabled}
        onChange={(e) => onChange(e.target.checked)}
        className="rounded border-border-strong text-indigo-600 dark:text-indigo-300 focus:ring-indigo-500 disabled:opacity-50"
      />
      <span>{label}</span>
    </label>
  );
}

export default function DeviceTrackPanel({
  deviceId,
  latestTs,
  maxPoints = 1000,
  scope,
}: DeviceTrackPanelProps) {
  // Выбор периода хранится как «пресет/ручной диапазон»; абсолютные границы
  // вычисляются в `queryFn` React Query — компонент остаётся чистым
  // (`react-hooks/purity`, `react-hooks/set-state-in-effect`).
  const [selection, setSelection] = useState<TrackSelection>(DEFAULT_TRACK_SELECTION);
  /** Показывать ли геозоны поверх трека (по умолчанию — да: это контекст трека). */
  const [showZones, setShowZones] = useState(true);
  /**
   * Обработка трека включена по умолчанию: цель — видеть маршрут, а не шум GPS.
   * При этом каждый шаг подписан, отключаем и виден в статистике — администратор
   * всегда может вернуть «сырые» данные.
   */
  const [hideOutliers, setHideOutliers] = useState(true);
  const [collapseStops, setCollapseStops] = useState(true);
  const [smoothLine, setSmoothLine] = useState(true);
  /** Слой точек трека (с кластеризацией разброса). */
  const [showPoints, setShowPoints] = useState(true);
  /**
   * Привязка к дорогам (map matching). По умолчанию **выключена**: исходный трек —
   * источник истины, привязка — подсказка, и её включает человек осознанно.
   */
  const [snapToRoads, setSnapToRoads] = useState(false);
  /** Профиль движения: `null` — «как в настройках» (серверное значение). */
  const [profileOverride, setProfileOverride] = useState<TrackProfile | null>(null);
  /** Источник карты — из раздела «Настройки» (внешний OSM по умолчанию). */
  const mapConfig = useMapConfig();
  /** UUID устройства (маршрут `/devices/:id`) — для возврата со страницы точки. */
  const { id: deviceUuid } = useParams<{ id: string }>();

  const { data: track, isLoading, isError, error } = useDeviceTrack(deviceId, selection, maxPoints);

  /**
   * Настройки привязки: включена ли она на сервере и настроен ли движок OSRM.
   * Переключатель активен только когда привязка действительно возможна — иначе
   * администратор включил бы «ничего» и не понял, почему линия не изменилась.
   */
  const { data: matching } = useTrackMatchingSettings();
  const profile: TrackProfile = profileOverride ?? matching?.profile ?? 'driving';
  const canSnap = Boolean(matching?.enabled && matching?.engineConfigured);
  const snapActive = canSnap && snapToRoads;
  const { data: snapped, isFetching: snappedLoading } = useSnappedTrack(
    deviceId,
    selection,
    profile,
    snapActive,
  );
  // Зоны нужны только для отрисовки поверх трека; запрашиваются тем же кэшем,
  // что и страница «Геозоны» (React Query дедуплицирует запросы).
  const { data: allZones } = useGeofences();

  /**
   * Подготовка трека к отображению (чистые функции `utils/track`): выбросы →
   * стоянки → сглаживание. Считается в `useMemo`, чтобы не пересчитывать геометрию
   * на каждом рендере родителя (он перерисовывается по таймеру `useTick`).
   */
  const prepared = useMemo(
    () =>
      prepareTrack(track ?? [], {
        filterOutliers: hideOutliers,
        collapseStops,
        simplify: smoothLine,
      }),
    [track, hideOutliers, collapseStops, smoothLine],
  );

  const points = useMemo(() => toLngLats(prepared.points), [prepared.points]);
  const segmentData = useMemo(() => trackSegmentFeatures(prepared.segments), [prepared.segments]);
  const pointData = useMemo(
    () => (showPoints ? trackPointFeatures(prepared.points) : null),
    [prepared.points, showPoints],
  );
  const stopData = useMemo(() => trackStopFeatures(prepared.stops), [prepared.stops]);
  /**
   * Привязанная линия — только когда сервер действительно вернул `SNAPPED`.
   * При `RAW` остаётся исходная линия, а причина показывается текстом ниже.
   */
  const snappedFeatures = useMemo(
    () => (snapActive && snapped?.source === 'SNAPPED' ? snappedRunFeatures(snapped.runs) : null),
    [snapActive, snapped],
  );
  const snappedConfidence = snapped?.confidence != null ? Math.round(snapped.confidence * 100) : null;
  /**
   * Точность последнего фикса (Этап C).
   *
   * <p>Берём самую свежую точку, у которой точность известна: у устройств со старым APK
   * поля нет вовсе, и это нормально — тогда круг просто не рисуется, а подпись говорит «—».
   * Круг показывает, где устройство может быть на самом деле, а не только где оно «по данным».
   * Поиск вынесен в чистую функцию (`utils/track`): цикл в теле компонента не даёт
   * React Compiler сохранить ручную мемоизацию.
   */
  const accuracy = useMemo(() => latestAccuracyPoint(prepared.points), [prepared.points]);

  /** Круг точности как полигон (в MapLibre нет «круга в метрах» — разворачиваем сами). */
  const accuracyCircle = useMemo(
    () =>
      accuracy
        ? {
            type: 'FeatureCollection' as const,
            features: [
              polygonFeature(closeRing(circleToPolygon(accuracy.lat, accuracy.lon, accuracy.meters))),
            ],
          }
        : null,
    [accuracy],
  );
  /**
   * Что сообщить о привязке: сколько точек легло на дороги и — если показатель осмыслен —
   * оценку движка.
   *
   * <p>`matchedPoints` — это **точки трека**, а не вершины линии, поэтому «привязано 168 из 181»
   * читается однозначно (сервер гарантирует `matchedPoints ≤ totalPoints`). Уверенность OSRM
   * на плотных треках падает до нуля, поэтому «0 %» не показываем: это свойство показателя,
   * а не приговор привязке — ориентир для администратора именно доля привязанных точек.
   */
  const snapDetails = [
    snapped?.matchedPoints != null && snapped.totalPoints != null
      ? `привязано ${snapped.matchedPoints} из ${snapped.totalPoints} точек`
      : null,
    snappedConfidence != null && snappedConfidence > 0 ? `оценка движка ${snappedConfidence} %` : null,
  ].filter((part): part is string => part != null);
  /** Подпись под картой: что именно сделала привязка (или почему не сделала). */
  const snapNote = !snapActive
    ? null
    : snapped?.source === 'SNAPPED'
      ? `Линия привязана к дорогам${snapDetails.length > 0 ? ` (${snapDetails.join(', ')})` : ''}. `
        + 'Это подсказка для чтения маршрута: исходные точки не изменялись.'
      : (snapped?.reason ?? 'Привязка не выполнена — показан исходный трек.');
  const stats = useMemo(
    () => trackSummary(prepared.points, prepared.segments, prepared.stops),
    [prepared],
  );
  const duration = prepared.points.length > 1
    ? formatDuration(prepared.points[0].ts, prepared.points[prepared.points.length - 1].ts)
    : '—';

  const groupId = scope?.groupId ?? null;
  const configurationId = scope?.configurationId ?? null;

  /**
   * Геозоны, влияющие на оповещения этого устройства (B2.5). Отбор повторяет
   * серверный (`GeofenceService.findApplicable`): показывать «зону вообще» рядом
   * с треком нельзя — администратор решит, что нарушение не сработало именно там,
   * где оно ожидалось.
   */
  const zones = useMemo(() => applicableGeofences(allZones ?? [], { groupId, configurationId }), [
    allZones,
    groupId,
    configurationId,
  ]);

  /** Геозоны в формате слоя карты (геометрия + подсказка). */
  const zoneOverlays = useMemo<GeofenceOverlay[]>(
    () =>
      zones.map((zone, index) => ({
        id: zone.id ?? `zone-${index}`,
        kind: zone.kind,
        centerLat: zone.centerLat,
        centerLon: zone.centerLon,
        radiusM: zone.radiusM,
        points: zone.points,
        tooltip: geofenceTooltip(zone),
      })),
    [zones]
  );

  const last = points[points.length - 1] ?? null;
  // Ссылка «Открыть точку» — на собственную страницу панели `/map-point`
  // (`buildPointMapHref`): сторонний вьюер TileServer метку не рисует (см. `config/map.ts`).
  const mapLink = last ? buildPointMapHref(last[1], last[0], deviceId, deviceUuid ? `/devices/${deviceUuid}` : undefined) : null;

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between">
        <p className="text-xs font-medium text-gray-500 uppercase tracking-wide">
          Трек за период
        </p>
        {latestTs ? (
          <p className="text-[11px] text-gray-400">
            Последняя точка: {new Date(latestTs).toLocaleString('ru-RU')}
          </p>
        ) : null}
      </div>

      <TrackRangePicker
        value={selection}
        onChange={setSelection}
        anchor={latestTs ?? null}
        loading={isLoading}
      />

      {/*
        Управление представлением трека. Все шаги обработки — явные и отключаемые:
        администратор должен видеть, что именно применено к данным, а не доверять
        «улучшению молча» (разбор — `memory-bank/systemPatterns.md`).
      */}
      <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5">
        <TrackToggle checked={hideOutliers} onChange={setHideOutliers} label="Скрыть выбросы GPS" />
        <TrackToggle checked={collapseStops} onChange={setCollapseStops} label="Схлопнуть стоянки" />
        <TrackToggle checked={smoothLine} onChange={setSmoothLine} label="Сгладить линию" />
        <TrackToggle checked={showPoints} onChange={setShowPoints} label="Точки трека" />
        {zones.length > 0 ? (
          <TrackToggle
            checked={showZones}
            onChange={setShowZones}
            label={`Показывать геозоны устройства (${zones.length})`}
          />
        ) : null}
      </div>

      {/*
        Привязка к дорогам — отдельный блок: это единственная опция, которая не
        «готовит данные», а подменяет геометрию результатом внешнего движка.
        Поэтому она вынесена из общей группы обработки и всегда подписана.
      */}
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5">
        <TrackToggle
          checked={snapActive}
          onChange={setSnapToRoads}
          label="Привязать к дорогам"
          disabled={!canSnap}
        />
        <label className="inline-flex items-center space-x-1.5 text-xs text-gray-600">
          <span>Профиль:</span>
          <select
            value={profile}
            disabled={!snapActive}
            onChange={(e) => setProfileOverride(e.target.value as TrackProfile)}
            className="rounded-lg border border-border px-2 py-0.5 text-xs focus:border-indigo-500
                       focus:ring-indigo-500 disabled:opacity-50"
          >
            <option value="driving">Авто</option>
            <option value="walking">Пешком</option>
          </select>
        </label>
        {snapActive && snappedLoading ? (
          <RefreshCw className="h-3.5 w-3.5 text-indigo-500 dark:text-indigo-400 animate-spin" />
        ) : null}
        {!canSnap ? (
          <span className="text-[11px] text-gray-400">
            {matching && !matching.engineConfigured
              ? 'Движок привязки не настроен на сервере'
              : 'Привязка выключена в настройках сервера'}
          </span>
        ) : null}
      </div>

      {isError ? (
        <div className="flex items-start space-x-2 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg p-3">
          <AlertTriangle className="h-4 w-4 text-amber-600 dark:text-amber-300 mt-0.5 flex-shrink-0" />
          <div className="text-xs text-amber-800 dark:text-amber-300">
            <p className="font-medium">Не удалось загрузить трек</p>
            <p className="mt-0.5">
              {error instanceof Error && error.message
                ? error.message
                : 'Проверьте доступность сервера панели'}
            </p>
          </div>
        </div>
      ) : null}

      <div className="rounded-lg overflow-hidden border border-border">
        <Suspense fallback={<div className="h-80 w-full rounded-lg bg-gray-50 animate-pulse" />}>
          <LocationMap
            points={points}
            segments={segmentData}
            snappedSegments={snappedFeatures}
            trackPoints={pointData}
            stops={stopData}
            accuracyCircle={accuracyCircle}
            config={mapConfig}
            zones={showZones ? zoneOverlays : []}
          />
        </Suspense>
      </div>

      <TrackLegend
        showGaps={stats.gaps > 0}
        showStops={collapseStops && stats.stops > 0}
        showPoints={showPoints}
      />

      {snapNote ? (
        <p className={`text-[11px] ${snapped?.source === 'SNAPPED' ? 'text-gray-500' : 'text-amber-700 dark:text-amber-300'}`}>
          {snapNote}
        </p>
      ) : null}

      {showZones && zones.length > 0 ? (
        <div className="flex flex-wrap gap-x-4 gap-y-1">
          {zones.map((zone, index) => (
            <p
              key={zone.id ?? `legend-${index}`}
              className="inline-flex items-center text-[11px] text-gray-600"
            >
              <ShieldCheck className="h-3 w-3 mr-1 text-amber-600 dark:text-amber-300" />
              {zone.name}
              <span className="text-gray-400 ml-1">— {geofenceGeometryLabel(zone)}</span>
            </p>
          ))}
        </div>
      ) : null}

      {!isLoading && zones.length === 0 && !isError ? (
        <p className="text-[11px] text-gray-400 italic">
          Геозоны к этому устройству не применяются: нет включённых зон, действующих на весь парк
          или совпадающих с его группой/конфигурацией.
        </p>
      ) : null}

      {!isLoading && stats.count === 0 && !isError ? (
        <p className="text-xs text-gray-400 italic">
          За выбранный период точек нет. Расширьте диапазон или проверьте, что устройство
          выгружает локацию.
        </p>
      ) : null}

      {stats.count > 0 ? (
        <div className="flex flex-wrap gap-2">
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Точек на карте</p>
            <p className={STAT_VALUE}>{stats.count}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Длительность</p>
            <p className={STAT_VALUE}>{duration}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Пройдено</p>
            <p className={STAT_VALUE}>{formatDistance(stats.lengthMeters)}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Разброс</p>
            <p className={STAT_VALUE}>{formatDistance(stats.spreadMeters)}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Средняя скорость</p>
            <p className={STAT_VALUE}>{formatSpeed(stats.avgSpeedKmh)}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Максимальная</p>
            <p className={STAT_VALUE}>{formatSpeed(stats.maxSpeedKmh)}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Стоянок</p>
            <p className={STAT_VALUE}>{stats.stops}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Разрывов</p>
            <p className={STAT_VALUE}>{stats.gaps}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Точность фикса</p>
            <p className={STAT_VALUE}>{accuracy ? `± ${formatDistance(accuracy.meters)}` : '—'}</p>
          </div>
        </div>
      ) : null}

      {/*
        Подписи «что именно применено»: числа совпадают с тем, что нарисовано,
        поэтому обработку видно и её можно проверить (а не поверить).
      */}
      {stats.count > 0 ? (
        <ul className="space-y-0.5 text-[11px] text-gray-400">
          {track && track.length !== stats.count ? (
            <li>
              На карте {stats.count} из {track.length} загруженных точек — разницу даёт обработка
              ниже.
            </li>
          ) : null}
          {prepared.removedOutliers > 0 ? (
            <li>
              <MapPin className="h-3 w-3 mr-1 inline" />
              Отброшено недостоверных точек: {prepared.removedOutliers} — недостижимая скорость за
              прошедшее время или совпадающие метки времени.
            </li>
          ) : null}
          {stats.gaps > 0 ? (
            <li>
              Штриховых участков: {stats.gaps} — между точками нет данных, поэтому путь там не
              рисуется. В «Пройдено» и в скорости такие участки не входят.
            </li>
          ) : null}
          {stats.stops > 0 ? (
            <li>
              Стоянок: {stats.stops} — устройство практически не перемещалось; чем дольше стоянка,
              тем больше круг на карте.
            </li>
          ) : null}
        </ul>
      ) : null}

      {mapLink ? (
        <a
          href={mapLink}
          className="inline-flex items-center text-xs text-indigo-600 dark:text-indigo-300 hover:underline"
        >
          <Route className="h-3 w-3 mr-1" />
          Открыть последнюю точку на карте
        </a>
      ) : null}
    </div>
  );
}
