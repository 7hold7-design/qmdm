import { useSearchParams, Link } from 'react-router';
import { MapPin, ArrowLeft } from 'lucide-react';
import LocationMap from '../components/map/LocationMap';
import { useMapConfig } from '../api/settings';

/**
 * Отдельная страница «точка на карте» (маршрут `/map-point`).
 *
 * <p><b>Зачем отдельная страница.</b> Кнопки «Открыть на карте» / «Открыть последнюю
 * точку на карте» раньше открывали внешний просмотрщик TileServer GL, который по хэшу
 * только центрирует карту и **метку не рисует** (см. `config/map.ts`). Здесь точка
 * показывается на **собственной** карте панели (`LocationMap`) — с гарантированным
 * маркером и тем же источником тайлов, что и трек устройства.
 *
 * <p>Параметры запроса: `lat`, `lon` (числа, обязательны), `label` (подпись, опционально).
 * Открывается в новой вкладке (`target="_blank"`), поэтому сессия берётся из `localStorage`
 * (маршрут защищён `ProtectedRoute`).
 */
export default function PointMap() {
  const [params] = useSearchParams();
  const config = useMapConfig();

  // Куда вернуться по «← Назад». Принимаем только **внутренний** путь (защита от
  // open-redirect: `//evil.com`, `https://…`); иначе — список устройств.
  const backRaw = params.get('back');
  const back =
    backRaw && backRaw.startsWith('/') && !backRaw.startsWith('//') ? backRaw : '/devices';

  const latRaw = params.get('lat');
  const lonRaw = params.get('lon');
  const label = params.get('label')?.trim() || undefined;
  const lat = latRaw != null ? Number(latRaw) : Number.NaN;
  const lon = lonRaw != null ? Number(lonRaw) : Number.NaN;
  const valid =
    Number.isFinite(lat) &&
    Number.isFinite(lon) &&
    Math.abs(lat) <= 90 &&
    Math.abs(lon) <= 180;

  return (
    <div className="space-y-4">
      <div className="flex items-center gap-2">
        <Link
          to={back}
          className="inline-flex items-center gap-1 text-sm text-indigo-600 dark:text-indigo-300 hover:underline"
        >
          <ArrowLeft className="h-4 w-4" /> Назад
        </Link>
        <span className="text-gray-300" aria-hidden="true">
          |
        </span>
        <MapPin className="h-5 w-5 text-indigo-600 dark:text-indigo-300" />
        <h1 className="text-xl font-semibold text-gray-800">Точка на карте</h1>
      </div>

      {valid ? (
        <>
          <div className="bg-surface p-4 rounded-xl border border-border">
            <p className="text-xs font-medium text-gray-500 uppercase tracking-wide">Координаты</p>
            <p className="text-sm font-semibold text-gray-900 mt-1 font-mono">
              {lat.toFixed(5)}, {lon.toFixed(5)}
            </p>
            {label ? <p className="text-xs text-gray-500 mt-0.5">{label}</p> : null}
          </div>

          <div className="rounded-lg overflow-hidden border border-border">
            {/* Высота — динамические единицы вьюпорта (`dvh`): адресная строка мобильного
                браузера не «съедает» карту (Modern Web Guidance: `responsive-design`). */}
            <LocationMap
              points={[]}
              config={config}
              pin={{ lat, lon, label }}
              className="h-[70dvh] min-h-80 w-full"
            />
          </div>
        </>
      ) : (
        <p className="text-sm text-gray-600">
          Некорректные координаты в ссылке. Вернитесь{' '}
          <Link to={back} className="text-indigo-600 dark:text-indigo-300 hover:underline">
            назад
          </Link>
          .
        </p>
      )}
    </div>
  );
}
