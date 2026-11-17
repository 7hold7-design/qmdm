import { useMemo, useState } from 'react';
import { MapPin, Route, ExternalLink, AlertTriangle, ShieldCheck } from 'lucide-react';
import { useDeviceTrack } from '../../api/locations';
import { useMapTileConfig } from '../../api/settings';
import { useGeofences } from '../../api/geofences';
import LocationMap from './LocationMap';
import TrackRangePicker from './TrackRangePicker';
import {
  toLatLngs,
  getTrackLengthMeters,
  getTrackSpreadMeters,
  formatDistance,
  formatDuration,
  DEFAULT_TRACK_SELECTION,
} from '../../utils/track';
import {
  applicableGeofences,
  geofenceGeometryLabel,
  geofenceTooltip,
} from '../../utils/geofence';
import type { DeviceScope } from '../../utils/geofence';
import type { GeofenceOverlay } from './LocationMap';
import type { TrackSelection } from '../../types';

/**
 * Карта трека устройства за выбранный период (вкладка «Геолокация»).
 *
 * Данные берутся из `GET /api/devices/{deviceId}/locations/track` (контракт D16):
 * точки отдаются сервером по возрастанию `ts` и уже прорежены до `maxPoints`.
 * Живое обновление — через SSE (`location.created`), поэтому собственный
 * поллинг здесь не нужен (оставлен редкий `refetchInterval` как страховка).
 *
 * Вынесен из `DeviceDetail` отдельным компонентом: там уже много логики,
 * а карта требует собственного состояния периода и жизненного цикла Leaflet.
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

/** Порог «устройство стоит»: разброс меньше этого значения считаем одной точкой. */
const STATIC_SPREAD_METERS = 50;

const STAT_CLASS = 'flex-1 min-w-[7rem] bg-gray-50 rounded-lg px-3 py-2';
const STAT_LABEL = 'text-[10px] font-medium text-gray-500 uppercase tracking-wide';
const STAT_VALUE = 'text-sm font-semibold text-gray-900 mt-0.5';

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
  /** Источник тайлов — из раздела «Настройки» (внешний OSM по умолчанию). */
  const tiles = useMapTileConfig();

  const { data: track, isLoading, isError, error } = useDeviceTrack(deviceId, selection, maxPoints);
  // Зоны нужны только для отрисовки поверх трека; запрашиваются тем же кэшем,
  // что и страница «Геозоны» (React Query дедуплицирует запросы).
  const { data: allZones } = useGeofences();

  const points = useMemo(() => toLatLngs(track ?? []), [track]);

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

  const stats = useMemo(() => {
    const items = track ?? [];
    if (items.length === 0) {
      return { count: 0, lengthMeters: 0, spreadMeters: 0, duration: '—', static: false };
    }
    const spread = getTrackSpreadMeters(items);
    return {
      count: items.length,
      lengthMeters: getTrackLengthMeters(items),
      spreadMeters: spread,
      duration: formatDuration(items[0].ts, items[items.length - 1].ts),
      static: spread < STATIC_SPREAD_METERS,
    };
  }, [track]);

  const last = points.length > 0 ? points[points.length - 1] : null;
  const osmLink = last
    ? `https://www.openstreetmap.org/?mlat=${last[0]}&mlon=${last[1]}` +
      `#map=16/${last[0]}/${last[1]}`
    : null;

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

      {zones.length > 0 ? (
        <label className="inline-flex items-center space-x-2 text-xs text-gray-600 cursor-pointer">
          <input
            type="checkbox"
            checked={showZones}
            onChange={(e) => setShowZones(e.target.checked)}
            className="rounded border-gray-300 text-indigo-600 focus:ring-indigo-500"
          />
          <span>
            Показывать геозоны устройства
            <span className="text-gray-400"> ({zones.length})</span>
          </span>
        </label>
      ) : null}

      {isError ? (
        <div className="flex items-start space-x-2 bg-amber-50 border border-amber-200 rounded-lg p-3">
          <AlertTriangle className="h-4 w-4 text-amber-600 mt-0.5 flex-shrink-0" />
          <div className="text-xs text-amber-800">
            <p className="font-medium">Не удалось загрузить трек</p>
            <p className="mt-0.5">
              {error instanceof Error && error.message
                ? error.message
                : 'Проверьте доступность сервера панели'}
            </p>
          </div>
        </div>
      ) : null}

      <div className="rounded-lg overflow-hidden border border-gray-100">
        <LocationMap
          points={points}
          tilesUrl={tiles.tilesUrl}
          maxNativeZoom={tiles.maxNativeZoom}
          attribution={tiles.attribution}
          zones={showZones ? zoneOverlays : []}
        />
      </div>

      {showZones && zones.length > 0 ? (
        <div className="flex flex-wrap gap-x-4 gap-y-1">
          {zones.map((zone, index) => (
            <p
              key={zone.id ?? `legend-${index}`}
              className="inline-flex items-center text-[11px] text-gray-600"
            >
              <ShieldCheck className="h-3 w-3 mr-1 text-amber-600" />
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
            <p className={STAT_LABEL}>Точек</p>
            <p className={STAT_VALUE}>{stats.count}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Длительность</p>
            <p className={STAT_VALUE}>{stats.duration}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Пройдено</p>
            <p className={STAT_VALUE}>{formatDistance(stats.lengthMeters)}</p>
          </div>
          <div className={STAT_CLASS}>
            <p className={STAT_LABEL}>Разброс</p>
            <p className={STAT_VALUE}>{formatDistance(stats.spreadMeters)}</p>
          </div>
        </div>
      ) : null}

      {stats.static && stats.count > 0 ? (
        <p className="text-[11px] text-gray-400 flex items-center">
          <MapPin className="h-3 w-3 mr-1" />
          Разброс менее {STATIC_SPREAD_METERS} м — устройство практически не перемещалось.
        </p>
      ) : null}

      {osmLink ? (
        <a
          href={osmLink}
          target="_blank"
          rel="noopener noreferrer"
          className="inline-flex items-center text-xs text-indigo-600 hover:underline"
        >
          <Route className="h-3 w-3 mr-1" />
          Открыть последнюю точку на OSM
          <ExternalLink className="h-3 w-3 ml-1" />
        </a>
      ) : null}
    </div>
  );
}
